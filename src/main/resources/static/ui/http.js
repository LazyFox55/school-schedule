/** API того же источника. Для каждой операции записи используется свежий CSRF-токен. */
export async function request(path, {method = "GET", data, signal, publicRequest = false, format = "json"} = {}) {
  const options = {method, signal, credentials: "same-origin", cache: "no-store"};
  if (method !== "GET") {
    const csrf = await request("/api/auth/csrf", {signal, publicRequest});
    options.headers = {[csrf.headerName]: csrf.token};
    if (data !== undefined) {
      options.headers["Content-Type"] = "application/json";
      options.body = JSON.stringify(data);
    }
  }
  let response;
  try {
    response = await fetch(path, options);
  } catch (error) {
    if (error.name === "AbortError") throw error;
    throw new Error("Не удалось связаться с сервером. Проверьте подключение и повторите попытку");
  }
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}));
    if (response.status === 401 && !publicRequest && !signal?.aborted) {
      window.dispatchEvent(new Event("session-expired"));
    }
    throw Object.assign(new Error(problem.detail || "Не удалось выполнить запрос"), {
      status: response.status, code: problem.code, fields: problem.fieldErrors,
      conflicts: problem.conflicts
    });
  }
  if (format === "pdf") {
    if (response.headers.get("Content-Type")?.split(";")[0].trim() !== "application/pdf") {
      throw new Error("Сервер не вернул файл PDF");
    }
    return {blob: await response.blob(), disposition: response.headers.get("Content-Disposition")};
  }
  return response.status === 204 ? null : response.json();
}

export function endpoint(path, values = {}) {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(values)) {
    if (value !== "" && value !== null && value !== undefined) query.set(key, value);
  }
  return query.size ? path + "?" + query : path;
}

/** Небольшие справочники для выбора с учётом всех страниц сервера. */
export async function choices(group, signal) {
  const items = [];
  let page = 0;
  let result;
  do {
    result = await request(endpoint("/api/" + group, {page, size: 100}), {signal});
    items.push(...result.items);
    page++;
  } while (page < result.totalPages);
  return items;
}
