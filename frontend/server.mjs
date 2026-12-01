import { readFile } from "node:fs/promises";
import { createServer, request as httpRequest } from "node:http";
import { request as httpsRequest } from "node:https";

const backend = new URL(process.env.CLUBSITE_API_ORIGIN || "http://127.0.0.1:8080");
if (!["http:", "https:"].includes(backend.protocol) || backend.username || backend.password ||
  backend.pathname !== "/" || backend.search || backend.hash) {
  throw new Error("CLUBSITE_API_ORIGIN에는 Spring Boot의 HTTP(S) 오리진을 입력해 주세요.");
}

const hopHeaders = [
  "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
  "proxy-connection", "te", "trailer", "transfer-encoding", "upgrade",
];

function endWithError(response, status, message) {
  response.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
  });
  response.end(JSON.stringify({ message }));
}

function forwardedHeaders(headers) {
  const excluded = new Set([
    ...hopHeaders,
    ...String(headers.connection ?? "").toLowerCase().split(",").map((name) => name.trim()),
  ]);
  return Object.fromEntries(Object.entries(headers).filter(([name]) => !excluded.has(name)));
}

function proxy(request, response, url) {
  const headers = forwardedHeaders(request.headers);
  delete headers.host;
  delete headers.forwarded;
  for (const name of Object.keys(headers)) {
    if (name.startsWith("x-forwarded-")) delete headers[name];
  }

  const send = backend.protocol === "https:" ? httpsRequest : httpRequest;
  const upstream = send(backend, { method: request.method, path: url.pathname + url.search, headers });
  upstream.setTimeout(60_000, () => upstream.destroy(new Error("Spring Boot request timed out")));
  upstream.on("response", (result) => {
    const replyHeaders = forwardedHeaders(result.headers);
    if (url.pathname.startsWith("/api/")) replyHeaders["cache-control"] = "no-store";
    response.writeHead(result.statusCode, replyHeaders);
    result.on("error", (error) => response.destroy(error));
    result.pipe(response);
  });
  upstream.on("error", () => {
    request.unpipe(upstream);
    request.resume();
    if (response.headersSent) response.destroy();
    else if (!response.destroyed) {
      endWithError(response, 502, "Spring Boot 서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.");
    }
  });
  request.on("error", (error) => upstream.destroy(error));
  response.on("close", () => {
    if (!response.writableFinished) upstream.destroy();
  });
  request.pipe(upstream);
}

const types = {
  html: "text/html; charset=utf-8",
  css: "text/css; charset=utf-8",
  js: "text/javascript; charset=utf-8",
  mjs: "text/javascript; charset=utf-8",
  png: "image/png",
  jpg: "image/jpeg",
  jpeg: "image/jpeg",
  webp: "image/webp",
};

const filesByRoute = {
  "/": "/index.html",
  "/admin": "/html/admin.html",
  "/admin/": "/html/admin.html",
};

createServer(async (request, response) => {
  try {
    const url = new URL(request.url, "http://localhost");
    const path = url.pathname;
    if (path.startsWith("/api/") || path.startsWith("/activity-photos/") ||
      path.startsWith("/uploads/") || path === "/actuator/health") {
      return proxy(request, response, url);
    }
    const staticPath = decodeURIComponent(path);
    const file = filesByRoute[path] ?? staticPath;
    const isPublic =
      /^\/(?:index\.html|html\/[\p{L}\d _-]+\.html|css\/[\p{L}\d _-]+\.css|js\/(?:home|jokbo|activity|admin|clubsite-api)\.js|js\/activity-archive\.mjs|img\/[\p{L}\d _-]+\.(?:png|jpe?g|webp))$/u;
    if (["GET", "HEAD"].includes(request.method) && staticPath !== "/html/admin.html" && isPublic.test(file)) {
      const content = await readFile(new URL("." + file, import.meta.url));
      response.writeHead(200, {
        "Content-Type": types[file.split(".").at(-1)],
      });
      return response.end(request.method === "HEAD" ? undefined : content);
    }
    return endWithError(response, 404, "페이지를 찾을 수 없어요.");
  } catch (error) {
    if (error.code === "ENOENT" || error instanceof URIError) {
      return endWithError(response, 404, "페이지를 찾을 수 없어요.");
    }
    return endWithError(response, 500, "서버 오류가 발생했어요.");
  }
}).listen(
  Number(process.env.PORT ?? 3000),
  process.env.HOST ?? "127.0.0.1",
  () => {
    console.log("아치셈틀 서버가 시작되었어요.");
  },
);
