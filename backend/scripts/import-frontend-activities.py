"""Import active posts from the frontend ZIP through the local Spring Boot server."""
import argparse
import getpass
import http.cookiejar
import json
import sqlite3
import tempfile
import urllib.error
import urllib.request
import uuid
import zipfile
from pathlib import Path


def read_posts(archive, db_path):
    with zipfile.ZipFile(archive) as source:
        with source.open("frontend/.activity-data/activities.sqlite") as snapshot:
            db_path.write_bytes(snapshot.read())
    with sqlite3.connect(db_path.as_uri() + "?mode=ro", uri=True) as db:
        records = db.execute("SELECT id, data FROM posts WHERE data IS NOT NULL ORDER BY id")
        for post_id, data in records:
            post = json.loads(data)
            photos = []
            for url in post.get("imageUrls") or ([post["imageUrl"]] if post.get("imageUrl") else []):
                if not url.startswith("/activity-photos/"):
                    raise ValueError("This snapshot includes a photo URL outside SQLite; import stopped.")
                photo_id = str(uuid.UUID(url.removeprefix("/activity-photos/")))
                photo = db.execute(
                    "SELECT type, bytes FROM photos WHERE id = ? AND post_id = ?", (photo_id, post_id)
                ).fetchone()
                if photo is None or photo[0] not in {"image/jpeg", "image/png", "image/webp"}:
                    raise ValueError("A SQLite photo is missing or has an unsupported type.")
                photos.append(photo)
            yield {"importId": str(uuid.UUID(post_id)), "title": post["title"],
                   "activityDate": post["activityDate"], "content": post.get("content") or ""}, photos


def multipart(fields, photos):
    boundary = "clubsite-" + uuid.uuid4().hex
    parts = []
    for key, value in fields.items():
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{key}"\r\n\r\n'.encode())
        parts.append(str(value).encode("utf-8") + b"\r\n")
    extensions = {"image/jpeg": "jpg", "image/png": "png", "image/webp": "webp"}
    for index, (content_type, data) in enumerate(photos, 1):
        parts.append((
            f'--{boundary}\r\nContent-Disposition: form-data; name="images"; '
            f'filename="photo-{index}.{extensions[content_type]}"\r\n'
            f'Content-Type: {content_type}\r\n\r\n'
        ).encode())
        parts.append(data + b"\r\n")
    parts.append(f"--{boundary}--\r\n".encode())
    return f"multipart/form-data; boundary={boundary}", b"".join(parts)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("frontend_zip", type=Path)
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--email")
    parser.add_argument("--check", action="store_true", help="Read the snapshot without sending requests.")
    args = parser.parse_args()

    with tempfile.TemporaryDirectory(prefix="clubsite-import-") as directory:
        posts = list(read_posts(args.frontend_zip, Path(directory) / "activities.sqlite"))
    print(f"Active posts: {len(posts)}, photos: {sum(len(photos) for _, photos in posts)}")
    if args.check or not posts:
        return

    cookies = http.cookiejar.CookieJar()
    client = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(cookies),
                                        urllib.request.ProxyHandler({}))
    base = f"http://127.0.0.1:{args.port}"

    def send(path, body=None, content_type=None):
        headers = {"Accept": "application/json"}
        if body is not None:
            csrf = send("/api/auth/csrf")
            if any(cookie.secure for cookie in cookies):
                raise SystemExit("For a local HTTP import, start Spring Boot with SESSION_COOKIE_SECURE=false.")
            headers.update({csrf["headerName"]: csrf["token"], "Content-Type": content_type})
        request = urllib.request.Request(base + path, data=body, headers=headers)
        try:
            with client.open(request, timeout=60) as response:
                return json.load(response)
        except urllib.error.HTTPError as error:
            raise SystemExit(f"{path}: HTTP {error.code}. Check the server log before retrying.") from None
        except urllib.error.URLError as error:
            raise SystemExit(f"{path}: {error.reason}") from None

    email = args.email or input("Admin email: ").strip()
    password = getpass.getpass("Admin password: ")
    send("/api/admin/session", json.dumps({"email": email, "password": password}).encode(), "application/json")
    for fields, photos in posts:
        content_type, body = multipart(fields, photos)
        post = send("/api/admin/activities/import", body, content_type)
        print(f"MySQL activity ID: {post['id']}")


if __name__ == "__main__":
    main()
