export async function api(path, options = {}) {
  const headers = new Headers(options.headers);
  headers.set("Accept", "application/json");
  const method = options.method ?? "GET";
  if (!["GET", "HEAD"].includes(method)) {
    const csrf = await api("/api/auth/csrf");
    if (!csrf?.headerName || !csrf.token) {
      throw new Error("보안 토큰을 받지 못했어요. 잠시 후 다시 시도해 주세요.");
    }
    headers.set(csrf.headerName, csrf.token);
  }

  let response;
  try {
    response = await fetch(path, { ...options, headers, credentials: "same-origin", cache: "no-store" });
  } catch {
    throw new Error("서버에 연결할 수 없어요. 잠시 후 다시 시도해 주세요.");
  }

  const data = response.headers.get("content-type")?.includes("json")
    ? await response.json().catch(() => null)
    : null;
  if (!response.ok) {
    const messages = {
      401: "로그인하거나 인증 정보를 확인해 주세요.",
      403: "이 요청을 처리할 권한이 없어요.",
      409: "이미 변경된 게시물이에요. 목록을 새로 불러와 주세요.",
      413: "업로드 요청이 서버에서 허용하는 용량을 초과했어요.",
      415: "서버에서 지원하지 않는 업로드 형식이에요.",
      429: "요청이 너무 많아요. 잠시 후 다시 시도해 주세요.",
    };
    const error = new Error(data?.message || data?.detail || messages[response.status] ||
      `서버에서 요청을 처리하지 못했어요. (HTTP ${response.status})`);
    error.status = response.status;
    throw error;
  }
  return data;
}

export function postJson(path, payload) {
  return api(path, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
}
