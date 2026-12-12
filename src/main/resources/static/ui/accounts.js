import {busy, button, closeModal, feedback, field, fillOptions, message, modal, node, ROLE_LABEL,
  select, showError, STATUS_LABEL} from "./components.js";
import {choices, endpoint, request} from "./http.js";
import {listView} from "./list-view.js";

const PATH = "/api/users";
const labelsOf = (group) => Object.entries(group);

export async function showAccounts(context) {
  const classes = await choices("classes", context.signal);
  if (context.signal.aborted) return;
  const classCodes = new Map(classes.map((item) => [item.id, item.code]));
  const statusFilter = select("status", labelsOf(STATUS_LABEL), "Все статусы");
  const roleFilter = select("role", [...labelsOf(ROLE_LABEL), ["UNASSIGNED", "Без роли"]], "Все роли");
  const profileName = (profile) => profile.fullName +
    (profile.classId ? " · " + (classCodes.get(profile.classId) || "Класс недоступен") : "");

  async function linked(account, signal) {
    if (account.studentId) return request("/api/students/" + account.studentId, {signal});
    if (account.teacherId) return request("/api/teachers/" + account.teacherId, {signal});
    return null;
  }

  function accountEditor(account, refresh, nextStatus = account.status) {
    modal(nextStatus === "ACTIVE" && account.status === "PENDING"
      ? "Подтверждение регистрации" : "Редактирование аккаунта", (body, signal) => {
      const currentStatus = select("status", labelsOf(STATUS_LABEL), null, nextStatus);
      const role = select("role", labelsOf(ROLE_LABEL), "Без роли", account.role);
      const error = feedback("alert");
      error.classList.add("feedback--error", "wide");
      const pickerContainer = node("div", {class: "wide"});
      const editor = node("form", {class: "form-grid"});
      const submit = button("Сохранить", null, {type: "submit", class: "control-button primary-button"});
      let selectedId = account.studentId || account.teacherId || null;
      let activePicker;

      function updatePicker(keep = false) {
        activePicker?.abort();
        activePicker = new AbortController();
        const pickerSignal = activePicker.signal;
        if (!keep) selectedId = null;
        role.disabled = currentStatus.value === "PENDING";
        if (role.disabled) role.value = "";
        role.required = currentStatus.value === "ACTIVE";
        pickerContainer.replaceChildren();
        const roles = {STUDENT: "students", TEACHER: "teachers"};
        const group = roles[role.value];
        if (!group) return;
        const id = selectedId;
        const status = feedback();
        const picker = select("profileId");
        const search = node("input", {type: "search", class: "control", name: "profileSearch",
          placeholder: "Введите часть ФИО", maxlength: 100});
        const pager = node("div", {class: "toolbar"});
        const selected = node("p", {class: "chosen-profile", role: "status"});
        const name = group === "students" ? "Ученик" : "Учитель";
        let page = 0;
        let running;
        let timer;
        pickerSignal.addEventListener("abort", () => {
          running?.abort();
          clearTimeout(timer);
        }, {once: true});

        function pick(item) {
          selectedId = item?.id ?? null;
          selected.textContent = item ? "Выбран профиль: " + profileName(item) : "Профиль не выбран";
        }

        async function render() {
          running?.abort();
          const query = new AbortController();
          running = query;
          message(status, "Загрузка профилей…");
          picker.disabled = true;
          try {
            const data = await request(endpoint("/api/" + group, {q: search.value, page, size: 20}),
              {signal: query.signal});
            if (query.signal.aborted) return;
            fillOptions(picker, data.items.map((item) => [item.id, profileName(item)]),
              "Выберите профиль", selectedId);
            picker.onchange = () => pick(data.items.find((item) => String(item.id) === picker.value));
            picker.disabled = false;
            message(status, data.items.length ? "" : "Профили не найдены");
            pager.replaceChildren(button("Предыдущие профили", () => { page--; render(); },
              {disabled: page === 0}),
            node("small", {}, "Страница " + (page + 1) + " из " + Math.max(data.totalPages, 1)),
            button("Следующие профили", () => { page++; render(); },
              {disabled: page + 1 >= data.totalPages}));
          } catch (failure) {
            if (!query.signal.aborted) showError(status, failure);
          }
        }

        pickerContainer.append(node("div", {class: "form-grid"},
          field("Поиск профиля", search), field(name, picker), status, selected, pager));
        search.addEventListener("input", () => {
          page = 0;
          running?.abort();
          clearTimeout(timer);
          timer = setTimeout(render, 250);
        });
        search.addEventListener("keydown", (event) => {
          if (event.key === "Enter") {
            event.preventDefault();
            clearTimeout(timer);
            page = 0;
            render();
          }
        });
        if (id) {
          request("/api/" + group + "/" + id, {signal: pickerSignal}).then((item) => {
            if (selectedId === id && !pickerSignal.aborted) pick(item);
          }).catch((failure) => {
            if (!pickerSignal.aborted) showError(status, failure);
          });
        } else {
          pick(null);
        }
        render();
      }

      signal.addEventListener("abort", () => activePicker?.abort(), {once: true});
      currentStatus.addEventListener("change", () => updatePicker(true));
      role.addEventListener("change", () => updatePicker());
      editor.addEventListener("submit", (event) => {
        event.preventDefault();
        busy(submit, async () => {
          message(error, "");
          const assignedRole = role.value || null;
          if ((assignedRole === "STUDENT" || assignedRole === "TEACHER") && !selectedId) {
            message(error, "Выберите связанный профиль");
            pickerContainer.querySelector("select")?.focus();
            return;
          }
          const data = {status: currentStatus.value, role: assignedRole,
            studentId: assignedRole === "STUDENT" ? selectedId : null,
            teacherId: assignedRole === "TEACHER" ? selectedId : null};
          try {
            await request(PATH + "/" + account.id, {method: "PATCH", data});
            if (!context.signal.aborted && account.email === context.profile.email) {
              await request("/api/profile", {signal: context.signal});
            }
            if (!signal.aborted) closeModal();
            refresh();
          } catch (failure) {
            if (!signal.aborted) showError(error, failure);
          }
        });
      });
      editor.append(field("Статус", currentStatus), field("Роль", role), pickerContainer, error,
        node("div", {class: "toolbar wide"}, submit, button("Отмена", closeModal)));
      body.append(node("p", {class: "account-address"}, account.email), editor);
      updatePicker(true);
    }, context.signal);
  }

  return listView(context, {
    title: "Аккаунты", path: PATH, columns: ["Электронная почта", "Роль", "Статус",
      "Связанный профиль", "Действия"], search: "Введите часть адреса",
    sort: [["email,asc", "Почта ↑"], ["email,desc", "Почта ↓"],
      ["status,asc", "Статус ↑"], ["status,desc", "Статус ↓"],
      ["role,asc", "Роль ↑"], ["role,desc", "Роль ↓"],
      ["id,asc", "Порядок добавления ↑"], ["id,desc", "Порядок добавления ↓"]],
    filters: [field("Статус", statusFilter), field("Роль", roleFilter)],
    filterValues: () => ({status: statusFilter.value, role: roleFilter.value}),
    rows: async (items, refresh, signal) => Promise.all(items.map(async (account) => {
      const profile = await linked(account, signal).catch((failure) => {
        if (failure.status === 404) return null;
        throw failure;
      });
      const action = account.status === "PENDING" ? "Подтвердить" :
        account.status === "ACTIVE" ? "Заблокировать" : "Разблокировать";
      const next = account.status === "ACTIVE" ? "BLOCKED" : "ACTIVE";
      return [account.email, ROLE_LABEL[account.role] || "Без роли", STATUS_LABEL[account.status],
        profile ? profileName(profile) : "—",
        node("div", {class: "table-actions"},
          button("Изменить", () => accountEditor(account, refresh),
            {"aria-label": "Изменить " + account.email}),
          button(action, () => accountEditor(account, refresh, next),
            {"aria-label": action + " " + account.email}))];
    }))
  });
}
