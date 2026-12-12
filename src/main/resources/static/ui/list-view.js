import {button, feedback, field, message, node, pageHeader, select, showError, table} from "./components.js";
import {endpoint, request} from "./http.js";

/** Серверная таблица с общими управлением запросами, поиском и пагинацией. */
export function listView(context, config) {
  const {workspace, signal} = context;
  const search = node("input", {type: "search", name: "q", class: "control", maxlength: 100,
    placeholder: config.search || "Введите часть названия"});
  const sort = select("sort", config.sort, null);
  const controls = node("form", {class: "toolbar", role: "search"},
    field("Поиск", search), field("Сортировка", sort), config.filters || []);
  const status = feedback();
  const error = feedback("alert");
  error.classList.add("feedback--error");
  const content = node("div", {"aria-busy": "false"});
  const pager = node("div", {class: "pagination", "aria-label": "Страницы"});
  const actions = config.create ? [button("Добавить", () => config.create(refresh),
    {class: "control-button primary-button"})] : [];
  workspace.replaceChildren(pageHeader(config.title, null, ...actions), controls, status, error,
    content, pager);

  let page = 0;
  let current;
  let timer;

  function queue() {
    page = 0;
    current?.abort();
    clearTimeout(timer);
    timer = setTimeout(refresh, 250);
  }
  search.addEventListener("input", queue);
  function reset() {
    clearTimeout(timer);
    page = 0;
    refresh();
  }
  controls.addEventListener("submit", (event) => {
    event.preventDefault();
    reset();
  });
  controls.addEventListener("change", (event) => {
    if (event.target !== search) reset();
  });
  signal.addEventListener("abort", () => {
    clearTimeout(timer);
    current?.abort();
  }, {once: true});

  async function refresh() {
    if (signal.aborted) return;
    current?.abort();
    const local = new AbortController();
    current = local;
    const params = {q: search.value.trim(), page, size: 20, sort: sort.value,
      ...config.filterValues?.()};
    message(error, "");
    message(status, "Загрузка записей…");
    content.setAttribute("aria-busy", "true");
    content.replaceChildren();
    pager.replaceChildren();
    try {
      const result = await request(endpoint(config.path, params), {signal: local.signal});
      if (local.signal.aborted || signal.aborted) return;
      if (page > 0 && result.items.length === 0 && page >= result.totalPages) {
        page = Math.max(0, result.totalPages - 1);
        refresh();
        return;
      }
      const rows = await config.rows(result.items, refresh, local.signal);
      if (local.signal.aborted || signal.aborted) return;
      message(status, result.items.length ? "" : "Записей нет");
      if (rows.length) content.append(table(config.columns, rows));
      if (result.totalPages > 0) {
        const previous = button("Назад", () => { page--; refresh(); }, {disabled: page === 0});
        const next = button("Далее", () => { page++; refresh(); },
          {disabled: page + 1 >= result.totalPages});
        pager.append(previous, node("span", {role: "status"},
          "Страница " + (page + 1) + " из " + result.totalPages + " · Записей: " + result.totalElements),
        next);
      }
    } catch (failure) {
      if (!local.signal.aborted && !signal.aborted) {
        message(status, "");
        showError(error, failure);
        error.append(button("Повторить загрузку", refresh));
      }
    } finally {
      if (!local.signal.aborted && !signal.aborted) content.setAttribute("aria-busy", "false");
    }
  }

  return refresh();
}
