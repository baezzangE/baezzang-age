import { Readable } from "node:stream";
import { pipeline } from "node:stream/promises";

const backend = process.env.CLUBSITE_API_ORIGIN ?? "http://127.0.0.1:8080";
const routes = new Map([
  ["/api/activities", ["GET", "POST"]],
  ["/api/activities/years", ["GET"]],
  ["/api/admin/activities", ["POST"]],
  ["/api/auth/csrf", ["GET"]],
  ["/api/admin/session", ["GET", "POST", "DELETE"]],
  ["/actuator/health", ["GET"]],
]);

export async function handleActivityRequest(request, response, url, json) {
  const path = url.pathname;
  const photo = /^(?:\/api)?\/activity-photos\/[0-9a-f-]{36}$/i.test(path);
  const item = /^\/api\/admin\/activities\/\d+$/.test(path);
  const allowed = photo ? ["GET", "HEAD"] : item ? ["PUT", "DELETE"] : routes.get(path);
  if (!allowed) return false;
  if (!allowed.includes(request.method)) {
    response.setHeader("Allow", allowed.join(", "));
    json(response, 405, { message: "지원하지 않는 요청 방식이에요." });
    return true;
  }

  try {
    const target = new URL(path + url.search, backend);
    const headers = { Accept: photo ? "image/*" : "application/json" };
    for (const name of ["content-type", "cookie", "if-match", "x-csrf-token"]) {
      if (request.headers[name]) headers[name] = request.headers[name];
    }
    const hasBody = ["POST", "PUT"].includes(request.method) && headers["content-type"];
    if (hasBody && request.headers["content-length"]) headers["content-length"] = request.headers["content-length"];
    const upstream = await fetch(target, {
      method: request.method,
      headers,
      ...(hasBody ? { body: request, duplex: "half" } : {}),
      redirect: "error",
      signal: AbortSignal.timeout(60_000),
    });
    const downstream = { "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" };
    const type = upstream.headers.get("content-type");
    if (type) downstream["Content-Type"] = type;
    const cookies = upstream.headers.getSetCookie();
    if (cookies.length) downstream["Set-Cookie"] = cookies;
    response.writeHead(upstream.status, downstream);
    if (upstream.body) await pipeline(Readable.fromWeb(upstream.body), response);
    else response.end();
  } catch {
    if (response.headersSent) response.destroy();
    else json(response, 502, { message: "Spring Boot 서버에 연결할 수 없어요." });
  }
  return true;
}
