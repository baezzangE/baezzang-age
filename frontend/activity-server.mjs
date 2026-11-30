import { createHash, randomBytes, randomUUID, timingSafeEqual } from "node:crypto";
import { mkdirSync } from "node:fs";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { fileURLToPath } from "node:url";
import { archiveYear, archivedActivities, freshmanWelcomeActivity } from "./js/activity-archive.mjs";

const backend = process.env.CLUBSITE_API_ORIGIN ?? "https://kimminjun-macbookair.tailf69d8d.ts.net";
const adminEmail = process.env.ADMIN_EMAIL?.trim().toLowerCase();
const digest = (value) => createHash("sha256").update(value).digest();
const passwordDigest = process.env.ADMIN_PASSWORD && digest(process.env.ADMIN_PASSWORD);
const sessionLifetime = 8 * 60 * 60 * 1000;
const sessions = new Map();
const attempts = new Map();
const yearPattern = /^[1-9]\d{3}$/;
const uuidPattern = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
const megabyte = 1024 * 1024;
const seoulDate = new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Seoul" });
let database;

setInterval(() => {
  for (const records of [sessions, attempts]) {
    for (const [key, record] of records) {
      if (record.expires <= Date.now()) records.delete(key);
    }
  }
}, 60_000).unref();

class RequestError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

function store() {
  if (database) return database;
  const directory = process.env.ACTIVITY_DATA_DIR || fileURLToPath(new URL("./.activity-data/", import.meta.url));
  mkdirSync(directory, { recursive: true });
  const db = new DatabaseSync(join(directory, "activities.sqlite"));
  db.exec(`
    CREATE TABLE IF NOT EXISTS posts (id TEXT PRIMARY KEY, year TEXT NOT NULL, data TEXT);
    CREATE TABLE IF NOT EXISTS photos (id TEXT PRIMARY KEY, post_id TEXT NOT NULL, type TEXT NOT NULL, bytes BLOB NOT NULL);
    CREATE INDEX IF NOT EXISTS photos_post ON photos(post_id);
  `);
  database = db;
  return db;
}

async function upstream(path, year) {
  if (!backend) return null;
  try {
    const target = new URL(path, backend);
    if (year) target.searchParams.set("year", year);
    const response = await fetch(target, {
      headers: { Accept: "application/json" },
      redirect: "error",
      signal: AbortSignal.timeout(2500),
    });
    if (!response.ok) {
      await response.body?.cancel();
      return null;
    }
    const data = await response.json();
    return Array.isArray(data) ? data : null;
  } catch {
    return null;
  }
}

function withRevision(post) {
  return { ...post, revision: digest(JSON.stringify(post)).toString("hex") };
}

async function listActivities(year) {
  const remote = await upstream("/api/activities", year);
  const useArchive = year === archiveYear ? !remote?.length :
    !year && !remote?.some((post) => post?.activityDate?.startsWith(archiveYear));
  const base = [...(remote ?? []), ...(useArchive ? archivedActivities : [])];
  const includesArchiveYear = !year || year === archiveYear;
  if (!useArchive && includesArchiveYear && !base.some((post) => post?.id === freshmanWelcomeActivity.id)) {
    base.unshift(freshmanWelcomeActivity);
  }
  const local = store().prepare("SELECT id, year, data FROM posts").all();
  const overridden = new Set(local.map(({ id }) => id));
  const surviving = base.filter((post) => post?.id != null && !overridden.has(String(post.id)));
  for (const row of local) {
    if (row.data && (!year || row.year === year)) surviving.push(JSON.parse(row.data));
  }
  return surviving.map(withRevision).sort((a, b) => (a.activityDate ?? "").localeCompare(b.activityDate ?? ""));
}

async function listYears() {
  const remote = await upstream("/api/activities/years");
  const local = store().prepare("SELECT DISTINCT year FROM posts WHERE data IS NOT NULL").all();
  return [...new Set([archiveYear, ...(remote ?? []).map(String), ...local.map(({ year }) => year)])]
    .filter((year) => yearPattern.test(year)).sort().reverse();
}

async function readBody(request, limit) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request.iterator({ destroyOnReturn: false })) {
    size += chunk.length;
    if (size > limit) throw new RequestError(413, "요청 용량이 너무 커요.");
    chunks.push(chunk);
  }
  return Buffer.concat(chunks, size);
}

function sessionToken(request) {
  return /(?:^|;\s*)activity_admin=([a-f0-9]{64})(?:;|$)/.exec(request.headers.cookie ?? "")?.[1];
}

function authorized(request) {
  return sessions.get(sessionToken(request))?.expires > Date.now();
}

function sessionCookie(request, token, seconds) {
  const local = /^(?:localhost|127\.0\.0\.1|\[::1\])(?::\d+)?$/.test(request.headers.host ?? "");
  const secure = local ? "" : "; Secure";
  return `activity_admin=${token}; Path=/api/admin; HttpOnly; SameSite=Strict; Max-Age=${seconds}${secure}`;
}

async function manageSession(request, response, json) {
  if (request.method === "GET") return json(response, 200, { loggedIn: authorized(request) });
  if (request.method === "DELETE") {
    sessions.delete(sessionToken(request));
    response.setHeader("Set-Cookie", sessionCookie(request, "", 0));
    return json(response, 200, { loggedIn: false });
  }
  if (request.method !== "POST") throw new RequestError(405, "지원하지 않는 요청이에요.");
  if (!adminEmail || !passwordDigest) throw new RequestError(503, "서버에 관리자 계정이 설정되어 있지 않아요.");
  const address = request.socket.remoteAddress;
  const now = Date.now();
  let attempt = attempts.get(address);
  if (!attempt || attempt.expires <= now) {
    attempt = { count: 0, expires: now + 60_000 };
    attempts.set(address, attempt);
  }
  if (++attempt.count > 10) throw new RequestError(429, "잠시 후 다시 로그인해 주세요.");
  const body = await readBody(request, 4096);
  let credentials;
  try {
    credentials = JSON.parse(body.toString("utf8"));
  } catch {
    throw new RequestError(400, "로그인 요청 형식을 확인해 주세요.");
  }
  const email = typeof credentials?.email === "string" && credentials.email.trim().toLowerCase();
  const password = typeof credentials?.password === "string" ? credentials.password : "";
  const correct = timingSafeEqual(digest(password), passwordDigest);
  if (!correct || email !== adminEmail) throw new RequestError(401, "이메일 또는 비밀번호를 확인해 주세요.");
  attempts.delete(address);
  sessions.delete(sessionToken(request));
  const token = randomBytes(32).toString("hex");
  sessions.set(token, { expires: now + sessionLifetime });
  response.setHeader("Set-Cookie", sessionCookie(request, token, sessionLifetime / 1000));
  return json(response, 200, { loggedIn: true });
}

const imageSignatures = {
  "image/jpeg": (bytes) => bytes.subarray(0, 3).equals(Buffer.from([0xff, 0xd8, 0xff])),
  "image/png": (bytes) => bytes.subarray(0, 8).equals(Buffer.from("89504e470d0a1a0a", "hex")),
  "image/webp": (bytes) => bytes.toString("ascii", 0, 4) === "RIFF" && bytes.toString("ascii", 8, 12) === "WEBP",
};

async function readPost(request) {
  const type = request.headers["content-type"];
  if (!type?.startsWith("multipart/form-data;")) throw new RequestError(415, "게시물 요청 형식을 확인해 주세요.");
  const bytes = await readBody(request, 32 * megabyte);
  let form;
  try {
    form = await new Response(bytes, { headers: { "Content-Type": type } }).formData();
  } catch {
    throw new RequestError(400, "게시물 입력값을 읽지 못했어요.");
  }
  const title = String(form.get("title") ?? "").trim();
  const activityDate = String(form.get("activityDate") ?? "");
  const content = String(form.get("content") ?? "").trim();
  const date = new Date(activityDate);
  if (!title || title.length > 120 || content.length > 2200 ||
      (activityDate && (!/^\d{4}-\d{2}-\d{2}$/.test(activityDate) ||
        !yearPattern.test(activityDate.slice(0, 4)) || !Number.isFinite(+date) ||
        date.toISOString().slice(0, 10) !== activityDate))) {
    throw new RequestError(400, "제목, 활동 날짜, 본문의 길이를 확인해 주세요.");
  }
  const retained = form.getAll("retainedImageUrls");
  const uploads = form.getAll("images");
  if (uploads.length && retained.length + uploads.length > 8) {
    throw new RequestError(400, "사진은 최대 8장까지 등록할 수 있어요.");
  }
  const photos = [];
  for (const file of uploads) {
    if (!(file instanceof File) || !Object.hasOwn(imageSignatures, file.type)) {
      throw new RequestError(415, "JPG, PNG, WebP 사진을 선택해 주세요.");
    }
    if (file.size > 8 * megabyte) throw new RequestError(413, "사진 한 장은 8MB까지 등록할 수 있어요.");
    const bytes = Buffer.from(await file.arrayBuffer());
    if (!imageSignatures[file.type](bytes)) throw new RequestError(415, "사진 형식을 확인해 주세요.");
    photos.push({ id: randomUUID(), type: file.type, bytes });
  }
  return { title, activityDate, content, retained, photos };
}

async function mutatePost(request, response, url, json, id) {
  const { method } = request;
  if ((!id && method !== "POST") || (id && method !== "PUT" && method !== "DELETE")) {
    throw new RequestError(405, "지원하지 않는 요청이에요.");
  }
  const year = url.searchParams.get("year");
  if (id && !yearPattern.test(year ?? "")) throw new RequestError(400, "기존 활동 연도를 확인해 주세요.");
  const input = method === "DELETE" ? null : await readPost(request);
  // Resolve the upstream record before checking the latest local revision and writing.
  const base = id ? (await listActivities(year)).find((post) => String(post.id) === id) : null;
  const db = store();
  db.exec("BEGIN IMMEDIATE");
  try {
    const row = id && db.prepare("SELECT data FROM posts WHERE id = ?").get(id);
    const current = row ? row.data && withRevision(JSON.parse(row.data)) : base;
    if (id && !current) throw new RequestError(404, "게시물을 찾을 수 없어요.");
    if (id && request.headers["if-match"] !== `"${current.revision}"`) {
      throw new RequestError(409, "게시물이 변경되었어요. 목록을 새로 불러온 뒤 다시 시도해 주세요.");
    }
    const key = id ?? randomUUID();
    let post = null;
    if (input) {
      const allowed = current?.imageUrls?.length ? current.imageUrls : (current?.imageUrl ? [current.imageUrl] : []);
      if (input.retained.some((photo) => !allowed.includes(photo))) {
        throw new RequestError(400, "기존 사진 목록이 올바르지 않아요.");
      }
      const savePhoto = db.prepare("INSERT INTO photos (id, post_id, type, bytes) VALUES (?, ?, ?, ?)");
      for (const photo of input.photos) savePhoto.run(photo.id, key, photo.type, photo.bytes);
      post = {
        id: key,
        title: input.title,
        activityDate: input.activityDate || (current ? current.activityDate ?? "" : seoulDate.format(new Date())),
        content: input.content,
        imageUrls: [...input.retained, ...input.photos.map((photo) => `/activity-photos/${photo.id}`)],
      };
    }
    const remove = db.prepare("DELETE FROM photos WHERE id = ? AND post_id = ?");
    for (const photo of db.prepare("SELECT id FROM photos WHERE post_id = ?").all(key)) {
      if (!post?.imageUrls.includes(`/activity-photos/${photo.id}`)) remove.run(photo.id, key);
    }
    db.prepare("INSERT OR REPLACE INTO posts (id, year, data) VALUES (?, ?, ?)")
      .run(key, post?.activityDate.slice(0, 4) || year, post ? JSON.stringify(post) : null);
    db.exec("COMMIT");
    return json(response, id ? 200 : 201, post ? withRevision(post) : { deleted: true, id });
  } catch (error) {
    db.exec("ROLLBACK");
    throw error;
  }
}

export async function handleActivityRequest(request, response, url, json) {
  const path = url.pathname;
  const admin = path === "/api/admin/session" || path === "/api/admin/activities" || path.startsWith("/api/admin/activities/");
  const publicApi = path === "/api/activities" || path === "/api/activities/years";
  if (!admin && !publicApi && !path.startsWith("/activity-photos/")) return false;
  try {
    if (admin) {
      if (request.method !== "GET" && request.headers["x-activity-admin"] !== "1") {
        throw new RequestError(403, "관리자 페이지에서 다시 시도해 주세요.");
      }
      if (path === "/api/admin/session") await manageSession(request, response, json);
      else {
        if (!authorized(request)) throw new RequestError(401, "관리자 로그인이 필요해요.");
        const id = path === "/api/admin/activities" ? null :
          decodeURIComponent(path.slice("/api/admin/activities/".length));
        if (id === "") throw new RequestError(404, "게시물을 찾을 수 없어요.");
        await mutatePost(request, response, url, json, id);
      }
    } else if (publicApi) {
      if (request.method !== "GET") throw new RequestError(405, "GET 요청만 지원해요.");
      const year = url.searchParams.get("year");
      if (year !== null && !yearPattern.test(year)) throw new RequestError(400, "활동 연도를 확인해 주세요.");
      json(response, 200, path.endsWith("/years") ? await listYears() : await listActivities(year));
    } else {
      if (!["GET", "HEAD"].includes(request.method)) throw new RequestError(405, "지원하지 않는 요청이에요.");
      const id = path.slice("/activity-photos/".length);
      const photo = uuidPattern.test(id) && store().prepare("SELECT type, bytes FROM photos WHERE id = ?").get(id);
      if (!photo) throw new RequestError(404, "사진을 찾을 수 없어요.");
      response.writeHead(200, { "Content-Type": photo.type, "X-Content-Type-Options": "nosniff", "Content-Length": photo.bytes.length });
      response.end(request.method === "HEAD" ? undefined : photo.bytes);
    }
  } catch (error) {
    if (!(error instanceof RequestError)) throw error;
    request.resume();
    json(response, error.status, { message: error.message });
  }
  return true;
}
