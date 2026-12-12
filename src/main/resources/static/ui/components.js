/** Создаёт элементы и добавляет текст через DOM без разбора HTML. */
export function node(tag, attrs = {}, ...children) {
  const element = document.createElement(tag);
  for (const [key, value] of Object.entries(attrs)) {
    if (value !== false && value !== null && value !== undefined) {
      element.setAttribute(key, value === true ? "" : value);
    }
  }
  element.append(...children.flat().filter((child) => child !== null && child !== undefined));
  return element;
}

export function button(text, action, attrs = {}) {
  const element = node("button", {type: "button", class: "control-button", ...attrs}, text);
  if (action) element.addEventListener("click", action);
  return element;
}

export function icon(name) {
  const namespace = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(namespace, "svg");
  svg.setAttribute("class", "icon");
  svg.setAttribute("aria-hidden", "true");
  const use = document.createElementNS(namespace, "use");
  use.setAttribute("href", "#icon-" + name);
  svg.append(use);
  return svg;
}

let fieldNumber = 0;

export function field(label, input) {
  if (!input.id) input.id = "field-" + ++fieldNumber;
  return node("div", {class: "field"}, node("label", {for: input.id}, label), input);
}

export function select(name, items = [], empty = "Выберите…", value = "") {
  const input = node("select", {name, class: "control"});
  fillOptions(input, items, empty, value);
  return input;
}

export function fillOptions(input, items, empty, value = input.value) {
  input.replaceChildren(
    ...(empty === null ? [] : [node("option", {value: ""}, empty)]),
    ...items.map(([id, label]) => node("option", {value: id}, label))
  );
  input.value = String(value ?? "");
  if (input.selectedIndex < 0 && input.options.length > 0) input.selectedIndex = 0;
}

export function pageHeader(title, subtitle, ...actions) {
  return node("header", {class: "page-header"},
    node("div", {}, node("h1", {tabindex: "-1"}, title), subtitle || ""),
    node("div", {class: "toolbar"}, actions));
}

export function feedback(kind = "status") {
  return node("div", {class: "feedback", role: kind, hidden: true});
}

export function message(box, text) {
  box.hidden = !text;
  box.textContent = text || "";
}

export function showError(box, error) {
  if (error.name === "AbortError") return;
  box.hidden = false;
  const conflicts = error.conflicts || [];
  box.replaceChildren(node("p", {}, conflicts.length ? "Конфликт расписания" : error.message));
  const reasons = [...(error.fields || []), ...conflicts];
  if (reasons.length) box.append(node("ul", {}, reasons.map((reason) => node("li", {}, reason.message))));
}

/** Не допускает параллельной отправки одного действия. */
export async function busy(control, task) {
  if (control.disabled) return;
  control.disabled = true;
  control.setAttribute("aria-busy", "true");
  try {
    await task();
  } finally {
    control.disabled = false;
    control.removeAttribute("aria-busy");
  }
}

export function table(headings, rows) {
  const scroll = node("div", {class: "table-scroll", tabindex: "0", role: "region",
    "aria-label": "Таблица записей"});
  const body = node("tbody", {}, rows.map((row) =>
    node("tr", {}, row.map((cell) => node("td", {}, cell)))));
  scroll.append(node("table", {class: "data-table"},
    node("thead", {}, node("tr", {}, headings.map((heading) => node("th", {scope: "col"}, heading)))),
    body));
  return scroll;
}

const dialog = document.querySelector("#modal");
let returnFocus;
let dialogSignal;
dialog.addEventListener("close", () => {
  if (dialog.open) return;
  dialogSignal?.abort();
  dialog.replaceChildren();
  if (returnFocus?.isConnected) returnFocus.focus();
});

export function closeModal() {
  if (dialog.open) {
    dialogSignal?.abort();
    dialog.close();
  }
}

/** Нативный dialog ограничивает фокус, поддерживает Escape и восстанавливает фокус при закрытии. */
export function modal(title, content, signal) {
  if (signal?.aborted) return;
  if (!dialog.open) returnFocus = document.activeElement;
  dialogSignal?.abort();
  const controller = new AbortController();
  dialogSignal = controller;
  signal?.addEventListener("abort", () => {
    if (dialogSignal === controller) closeModal();
  }, {once: true});
  const body = node("div", {class: "modal-body"});
  const heading = node("h2", {id: "modal-title", tabindex: "-1"}, title);
  const close = button("Закрыть", closeModal, {"aria-label": "Закрыть окно"});
  dialog.replaceChildren(node("header", {class: "modal-header"}, heading, close), body);
  if (!dialog.open) dialog.showModal();
  heading.focus();
  content(body, controller.signal);
}

export function confirmRemoval(title, description, remove, signal) {
  modal(title, (body, dialogSignal) => {
    const error = feedback("alert");
    error.classList.add("feedback--error");
    const submit = button("Удалить", () => busy(submit, async () => {
      message(error, "");
      try {
        await remove();
        if (!dialogSignal.aborted) closeModal();
      } catch (failure) {
        if (!dialogSignal.aborted) showError(error, failure);
      }
    }), {class: "control-button danger-button"});
    body.append(node("p", {}, description), error,
      node("div", {class: "toolbar"}, button("Отмена", closeModal), submit));
  }, signal);
}

export const ROLE_LABEL = {STUDENT: "Ученик", TEACHER: "Учитель", ADMIN: "Администратор"};
export const STATUS_LABEL = {PENDING: "Ожидает подтверждения", ACTIVE: "Активен",
  BLOCKED: "Заблокирован"};
export const classChoices = (classes) => classes.map(({id, code}) => [id, code]);
export const subgroupLabel = (number) => number ? "Подгруппа " + number : "Без подгруппы";
