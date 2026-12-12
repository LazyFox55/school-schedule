import {busy, button, classChoices, closeModal, confirmRemoval, feedback, field, fillOptions,
  message, modal, node, select, showError, subgroupLabel} from "./components.js";
import {choices, endpoint, request} from "./http.js";
import {listView} from "./list-view.js";
import {subgroupField} from "./subgroup-field.js";

const directories = {
  students: {title: "Ученики", field: "fullName", label: "ФИО", maximum: 160,
    columns: ["ФИО", "Класс", "Подгруппа", "Действия"]},
  teachers: {title: "Учителя", field: "fullName", label: "ФИО", maximum: 160,
    columns: ["ФИО", "Действия"]},
  classes: {title: "Классы", field: "code", label: "Код класса", maximum: 12,
    columns: ["Код класса", "Подгруппы", "Действия"]},
  subjects: {title: "Предметы", field: "name", label: "Название предмета", maximum: 100,
    columns: ["Название", "Действия"]},
  classrooms: {title: "Кабинеты", field: "code", label: "Код кабинета", maximum: 12,
    columns: ["Код кабинета", "Действия"]}
};

const pairPath = (id) => endpoint("/api/subgroups", {classId: id});

export async function showDirectory(context, group) {
  const directory = directories[group];
  const path = "/api/" + group;
  const isStudent = group === "students";
  const isClass = group === "classes";
  const classes = isStudent ? await choices("classes", context.signal) : [];
  if (context.signal.aborted) return;
  const labels = classChoices(classes);
  const classFilter = select("classId", labels, "Все классы");
  const subgroupFilter = select("subgroupNumber",
    [["1", "Подгруппа 1"], ["2", "Подгруппа 2"], ["NONE", "Без подгруппы"]], "Все");
  subgroupFilter.disabled = true;
  classFilter.addEventListener("change", () => {
    subgroupFilter.value = "";
    subgroupFilter.disabled = !classFilter.value;
  });

  function form(entry, refresh) {
    modal(entry ? "Редактирование записи" : "Добавление записи", (body, signal) => {
      const value = node("input", {class: "control", name: directory.field, maxlength: directory.maximum,
        required: true, autocomplete: "off", value: entry?.[directory.field] ?? ""});
      const classInput = select("classId", labels, "Выберите класс", entry?.classId);
      classInput.required = true;
      const subgroup = select("subgroupNumber", [], "Без подгруппы");
      const error = feedback("alert");
      error.classList.add("feedback--error", "wide");
      const form = node("form", {class: "form-grid"});
      const submit = button("Сохранить", null, {type: "submit", class: "control-button primary-button"});
      let saving = false;
      const pairField = isStudent ? subgroupField({
        classInput, input: subgroup, unassigned: "Без подгруппы", original: entry,
        signal, onState: sync
      }) : null;

      function sync() {
        submit.disabled = saving || (pairField !== null && !pairField.ready());
      }

      form.addEventListener("submit", (event) => {
        event.preventDefault();
        if (signal.aborted || (pairField && !pairField.ready())) return;
        busy(submit, async () => {
          saving = true;
          message(error, "");
          const text = value.value.trim();
          if (!text) {
            message(error, "Заполните поле " + directory.label);
            value.focus();
            return;
          }
          const data = {[directory.field]: text};
          if (isStudent) {
            data.classId = Number(classInput.value);
            data.subgroupNumber = subgroup.value ? Number(subgroup.value) : null;
          }
          try {
            await request(entry ? path + "/" + entry.id : path,
              {method: entry ? "PUT" : "POST", data});
            if (!signal.aborted) closeModal();
            refresh();
          } catch (failure) {
            if (signal.aborted) return;
            showError(error, failure);
            if (pairField && failure.code === "REFERENCE_CHANGED") {
              try {
                const latest = await choices("classes", signal);
                if (signal.aborted) return;
                fillOptions(classInput, classChoices(latest), "Выберите класс");
                await pairField.load();
                if (!signal.aborted) {
                  error.append(node("p", {}, "Обновлены классы и подгруппы. Проверьте назначение"));
                }
              } catch (reloadFailure) {
                if (!signal.aborted) showError(error, reloadFailure);
              }
            }
          }
        }).finally(() => {
          saving = false;
          sync();
        });
      });
      const name = field(directory.label, value);
      name.classList.add("wide");
      form.append(name);
      if (isStudent) {
        form.append(field("Класс", classInput), field("Подгруппа", subgroup));
        pairField.box.classList.add("wide");
        form.append(pairField.box);
        pairField.load();
      }
      form.append(error, node("div", {class: "toolbar wide"},
        submit, button("Отмена", closeModal)));
      body.append(form);
    }, context.signal);
  }

  function pair(entry, enabled, refresh) {
    modal("Подгруппы класса " + entry.code, (body, signal) => {
      const error = feedback("alert");
      error.classList.add("feedback--error");
      const save = button(enabled ? "Отключить подгруппы" : "Включить подгруппы",
        () => busy(save, async () => {
          message(error, "");
          try {
            await request("/api/subgroups/" + entry.id, {method: "PUT", data: {enabled: !enabled}});
            if (!signal.aborted) closeModal();
            refresh();
          } catch (failure) {
            if (!signal.aborted) showError(error, failure);
          }
        }), {class: "control-button primary-button"});
      body.append(node("p", {}, enabled
        ? "Обе подгруппы будут отключены вместе. Сначала измените назначения связанных учеников и уроков"
        : "В классе одновременно появятся подгруппы 1 и 2"),
      error, node("div", {class: "toolbar"}, button("Отмена", closeModal), save));
    }, context.signal);
  }

  const sort = [[directory.field + ",asc", directory.label + " ↑"],
    [directory.field + ",desc", directory.label + " ↓"], ["id,asc", "Порядок добавления ↑"],
    ["id,desc", "Порядок добавления ↓"]];
  if (isStudent) sort.push(["classId,asc", "Класс ↑"], ["classId,desc", "Класс ↓"],
    ["subgroupNumber,asc", "Подгруппа ↑"], ["subgroupNumber,desc", "Подгруппа ↓"]);

  return listView(context, {
    title: directory.title, path, columns: directory.columns, sort,
    search: directory.field === "fullName" ? "Введите часть имени" : "Введите часть названия",
    filters: isStudent ? [field("Класс", classFilter), field("Подгруппа", subgroupFilter)] : [],
    filterValues: () => isStudent ? {classId: classFilter.value,
      subgroupNumber: subgroupFilter.value} : {},
    create: (refresh) => form(null, refresh),
    rows: async (items, refresh, signal) => Promise.all(items.map(async (entry) => {
      const value = entry[directory.field];
      const actions = node("div", {class: "table-actions"},
        button("Изменить", () => form(entry, refresh), {"aria-label": "Изменить " + value}),
        button("Удалить", () => confirmRemoval("Удаление записи",
          'Удалить запись "' + value + '"?', async () => {
            await request(path + "/" + entry.id, {method: "DELETE"});
            refresh();
          }, context.signal), {"aria-label": "Удалить " + value}));
      if (isClass) {
        const {enabled} = await request(pairPath(entry.id), {signal});
        actions.append(button("Подгруппы", () => pair(entry, enabled, refresh),
          {"aria-label": "Подгруппы класса " + entry.code}));
        return [value, enabled ? "Подгруппы 1 и 2" : "Нет", actions];
      }
      if (isStudent) {
        return [value, classes.find((item) => item.id === entry.classId)?.code ?? "Класс недоступен",
          subgroupLabel(entry.subgroupNumber), actions];
      }
      return [value, actions];
    }))
  });
}
