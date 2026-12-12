import {busy, button, closeModal, feedback, field, fillOptions, message, modal, node, select,
  showError, table} from "./components.js";
import {DAYS} from "./date.js";
import {choices, endpoint, request} from "./http.js";
import {subgroupField} from "./subgroup-field.js";

const PATH = "/api/schedule";

export function editLesson(settings) {
  const {id, signal, onChange} = settings;
  modal(id ? "Редактирование урока" : "Добавление урока", (body, dialogSignal) => {
    const loading = feedback();
    message(loading, "Загрузка данных урока…");
    body.append(loading);
    setup(body, dialogSignal).catch((error) => {
      if (!dialogSignal.aborted) {
        showError(loading, error);
        loading.classList.add("feedback--error");
        loading.setAttribute("role", "alert");
      }
    });
  }, signal);

  async function setup(body, signal) {
    const detail = id ? await request(PATH + "/" + id, {signal}) : null;
    if (signal.aborted) return;
    const version = detail?.version;
    const classInput = select("classId");
    const subgroup = select("subgroupNumber", [], "Весь класс");
    const subject = select("subjectId");
    const teacher = select("teacherId");
    const room = select("classroomId");
    const weekday = select("weekday", DAYS.map((name, index) => [index + 1, name]), null,
      detail?.weekday || (settings.day <= 5 ? settings.day : 1));
    const lesson = select("lessonNumber", settings.slots.map((slot) => [
      slot.lessonNumber, slot.lessonNumber + " · " + slot.startsAt + "–" + slot.endsAt
    ]), null, detail?.lessonNumber || 1);
    for (const input of [classInput, subject, teacher, room, weekday, lesson]) input.required = true;
    const problem = feedback("alert");
    problem.classList.add("feedback--error", "wide");
    const optionsBox = node("div", {class: "wide", "aria-live": "polite"});
    const editor = node("form", {class: "form-grid", "aria-label": "Поля урока"});
    const save = button("Сохранить", null, {type: "submit", class: "control-button primary-button"});
    const submitOptions = button("Подобрать время и кабинет", () => findOptions());
    const reload = button("Загрузить актуальную карточку", () => editLesson(settings), {hidden: true});
    const deletePanel = node("div", {class: "feedback wide", hidden: true});
    const remove = id ? button("Удалить урок", () => confirmDelete(), {class: "control-button danger-button"})
      : null;
    let requestOptions;
    let versionStale = false;
    let waitingForData = false;
    let saving = false;
    let slotConflict = false;
    const pairField = subgroupField({classInput, input: subgroup, unassigned: "Весь класс",
      original: detail, signal, onState: syncControls});
    pairField.box.classList.add("wide");

    function clearOptions() {
      requestOptions?.abort();
      optionsBox.replaceChildren();
    }
    function clearSlotConflict() {
      if (slotConflict) {
        slotConflict = false;
        message(problem, "");
      }
    }
    function syncControls() {
      save.disabled = saving || waitingForData || versionStale || !pairField.ready();
      if (remove) remove.disabled = saving || waitingForData || versionStale;
      submitOptions.disabled = saving || waitingForData || !pairField.ready();
    }
    signal.addEventListener("abort", () => {
      requestOptions?.abort();
    }, {once: true});

    function selection() {
      return {
        classId: Number(classInput.value), subgroupNumber: subgroup.value ? Number(subgroup.value) : null,
        subjectId: Number(subject.value), teacherId: Number(teacher.value)
      };
    }

    async function loadChoices(useCurrent = false) {
      const current = useCurrent ? {
        classId: classInput.value, subgroupNumber: subgroup.value, subjectId: subject.value,
        teacherId: teacher.value, classroomId: room.value
      } : detail ?? {classId: settings.classId, classroomId: settings.classroomId};
      waitingForData = true;
      syncControls();
      try {
        const [classes, subjects, teachers, rooms] = await Promise.all(
          ["classes", "subjects", "teachers", "classrooms"].map((group) => choices(group, signal))
        );
        fillOptions(classInput, classes.map((item) => [item.id, item.code]), "Выберите класс",
          current.classId);
        fillOptions(subject, subjects.map((item) => [item.id, item.name]), "Выберите предмет",
          current.subjectId);
        fillOptions(teacher, teachers.map((item) => [item.id, item.fullName]), "Выберите учителя",
          current.teacherId);
        fillOptions(room, rooms.map((item) => [item.id, item.code]), "Выберите кабинет",
          current.classroomId);
        await pairField.load();
        if (!classes.length || !subjects.length || !teachers.length || !rooms.length) {
          optionsBox.replaceChildren(node("p", {class: "feedback"},
            "Для записи урока заполните справочники классов, предметов, учителей и кабинетов"));
        }
      } finally {
        waitingForData = false;
        syncControls();
      }
    }

    classInput.addEventListener("change", clearOptions);
    for (const input of [subgroup, subject, teacher]) input.addEventListener("change", clearOptions);
    editor.addEventListener("change", clearSlotConflict);

    async function handleFailure(error) {
      if (signal.aborted) return;
      slotConflict = error.code === "SCHEDULE_CONFLICT";
      showError(problem, error);
      if (error.code === "LESSON_CHANGED") {
        versionStale = true;
        problem.append(node("p", {}, "Загрузите карточку и сверьте свои изменения"));
        reload.hidden = false;
      } else if (error.code === "REFERENCE_CHANGED") {
        clearOptions();
        try {
          await loadChoices(true);
          problem.append(node("p", {}, "Справочники обновлены. Проверьте и повторно выберите значения"));
        } catch (failure) {
          showError(problem, failure);
        }
      }
    }

    async function findOptions() {
      for (const input of [classInput, subject, teacher]) {
        if (!pairField.ready() || !input.reportValidity()) return;
      }
      clearOptions();
      const controller = new AbortController();
      requestOptions = controller;
      optionsBox.append(node("p", {}, "Поиск свободных вариантов…"));
      try {
        const data = await request(endpoint(PATH + "/options", {...selection(), excludeLessonId: id}),
          {signal: controller.signal});
        if (controller.signal.aborted || signal.aborted) return;
        const rows = data.options.map((option) => [
          DAYS[option.weekday - 1], String(option.lessonNumber),
          option.startsAt + "–" + option.endsAt, option.classroomCode,
          button("Выбрать", () => {
            weekday.value = option.weekday;
            lesson.value = option.lessonNumber;
            room.value = option.classroomId;
            clearSlotConflict();
            optionsBox.replaceChildren(node("p", {role: "status"},
              "Выбрано: " + DAYS[option.weekday - 1] + ", " + option.lessonNumber +
              " урок, кабинет " + option.classroomCode));
            room.focus();
          })
        ]);
        if (!rows.length) {
          optionsBox.replaceChildren(node("p", {}, data.message));
        } else {
          const result = table(["День", "Урок", "Время", "Кабинет", "Действие"], rows);
          result.classList.add("options-table");
          optionsBox.replaceChildren(node("p", {}, "Доступно вариантов: " + rows.length), result);
        }
      } catch (error) {
        if (!controller.signal.aborted && !signal.aborted) showError(optionsBox, error);
      }
    }

    function confirmDelete() {
      deletePanel.hidden = false;
      const cancel = button("Отмена", () => {
        deletePanel.hidden = true;
        remove.focus();
      });
      const confirm = button("Подтвердить удаление", () => busy(confirm, async () => {
        message(problem, "");
        try {
          await request(endpoint(PATH + "/" + id, {expectedVersion: version}), {method: "DELETE"});
          if (!signal.aborted) closeModal();
          onChange();
        } catch (error) {
          if (signal.aborted) return;
          deletePanel.hidden = true;
          await handleFailure(error);
          syncControls();
        }
      }), {class: "control-button danger-button"});
      deletePanel.replaceChildren(
        node("p", {}, detail.subjectName + " · " + detail.classCode + " · " +
          DAYS[detail.weekday - 1] + " · " + detail.lessonNumber + " урок"),
        node("p", {}, "Урок будет удалён из повторяющегося недельного расписания для всех недель"),
        node("div", {class: "toolbar"}, cancel, confirm));
      cancel.focus();
    }

    editor.addEventListener("submit", (event) => {
      event.preventDefault();
      if (signal.aborted || versionStale || !pairField.ready()) return;
      busy(save, async () => {
        saving = true;
        syncControls();
        message(problem, "");
        const data = {...selection(), weekday: Number(weekday.value), lessonNumber: Number(lesson.value),
          classroomId: Number(room.value)};
        if (id) data.expectedVersion = version;
        try {
          await request(id ? PATH + "/" + id : PATH, {method: id ? "PUT" : "POST", data});
          if (!signal.aborted) closeModal();
          onChange();
        } catch (error) {
          await handleFailure(error);
        }
      }).finally(() => {
        saving = false;
        syncControls();
      });
    });

    editor.append(field("Класс", classInput), field("Подгруппа", subgroup), field("Предмет", subject),
      field("Учитель", teacher), field("Кабинет", room), field("День недели", weekday),
      field("Номер урока", lesson), node("div", {class: "toolbar wide"}, submitOptions),
      optionsBox, pairField.box, problem, deletePanel, node("div", {class: "toolbar wide"},
        save, remove, reload, button("Отмена", closeModal)));
    body.replaceChildren(editor);
    try {
      await loadChoices();
    } catch (error) {
      if (!signal.aborted) showError(problem, error);
    }
  }
}
