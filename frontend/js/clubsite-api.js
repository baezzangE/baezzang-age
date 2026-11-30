export async function api(path, options = {}) {
  const headers = new Headers(options.headers);
  if (options.method && options.method !== "GET") {
    const csrf = await api("/api/auth/csrf");
    headers.set(csrf.headerName, csrf.token);
  }
  const response = await fetch(path, { ...options, headers });
  const data = await response.json().catch(() => null);
  if (!response.ok || !data) {
    const error = new Error(data?.message ?? "서버 응답을 받지 못했어요. 잠시 후 다시 시도해 주세요.");
    error.status = response.status;
    throw error;
  }
  return data;
}

