import {button, feedback, field, fillOptions, message, node, pageHeader, select, showError} from "./components.js";
import {addDays, addMonths, formatDate, mondayIndex} from "./date.js";
import {choices, endpoint, request} from "./http.js";
import {editLesson} from "./lesson-editor.js";
import {downloadSchedule} from "./schedule-pdf.js";

const SHORT_DAYS = ["Пн", "Вт", "Ср", "Чт", "Пт"];
const colors = ["math", "english", "history", "biology", "russian"];
const namedColors = new Map([
  ["математика", "math"], ["английский язык", "english"], ["история", "history"],
  ["биология", "biology"], ["русский язык", "russian"]
]);

function dateButton(className, date, label, today, selected, action) {
  const item = button(label, () => action(date, className), {
    class: className + (today === date ? " is-today" : "") + (selected === date ? " is-selected" : ""),
    "aria-label": formatDate(date, "day"), "aria-pressed": String(date === selected),
    "aria-current": today === date ? "date" : null, "data-date": date
  });
  return item;
}

function card(lesson, daily, showClass, editable, startEdit) {
  const tag = editable ? "button" : "div";
  const color = namedColors.get(lesson.subjectName.toLowerCase()) ||
    colors[(lesson.subjectId - 1) % colors.length];
  const visibleClass = showClass ? lesson.classCode : null;
  const subgroup = lesson.subgroupNumber ? "Подгруппа " + lesson.subgroupNumber : null;
  const room = "Каб. " + lesson.classroomCode;
  const context = [visibleClass, subgroup].filter(Boolean).join(" · ");
  const item = node(tag, {class: "lesson-card" + (daily ? "" : " lesson-card--week"),
    type: editable ? "button" : null, "data-subject": color, "data-lesson-id": lesson.id,
    "aria-label": editable ? "Редактировать: " + lesson.subjectName + ", " + room : null},
  node("strong", {class: "lesson-card__subject"}, lesson.subjectName),
  node("span", {class: "lesson-card__details"},
    node("span", {class: "lesson-card__line"},
      daily ? lesson.startsAt + "–" + lesson.endsAt + " · " + room : room),
    daily ? node("span", {class: "lesson-card__line"}, lesson.teacherName) : null,
    context ? node("span", {class: "lesson-card__line"}, context) : null));
  if (editable) item.addEventListener("click", () => startEdit(lesson.id));
  return item;
}

export async function showSchedule(context, route) {
  const {workspace, profile, signal, preferences} = context;
  const editable = profile.role === "ADMIN";
  const scope = route === "classroom" ? "classroom" :
    (editable || route === "classes-schedule") ? "class" : "self";
  const key = scope === "class" ? "classId" : "classroomId";
  const group = scope === "class" ? "classes" : "classrooms";
  const title = route === "classroom" ? "Занятость кабинетов" :
    route === "classes-schedule" ? "Расписание классов" : "Расписание";
  const subtitle = node("p");
  const error = feedback("alert");
  error.classList.add("feedback--error");
  const loading = feedback();
  const notice = feedback();
  const toolbar = node("div", {class: "toolbar date-toolbar"});
  const weekHead = node("thead", {id: "week-head"});
  const weekBody = node("tbody", {id: "week-body"});
  const grid = node("div", {class: "week-scroll", role: "region", tabindex: "0",
    "aria-label": "Недельное расписание", hidden: true},
  node("table", {class: "week-grid"},
    node("caption", {class: "sr-only"}, "Расписание уроков по дням недели"), weekHead, weekBody));
  const add = button("Добавить урок", () => startEdit(null), {
    class: "control-button primary-button", hidden: !editable || scope !== "class"
  });
  const pdf = button("Скачать PDF", () => {
    if (!active || signal.aborted) return;
    downloadSchedule({scope, date: active.week.date,
      ...(scope === "self" ? {} : {[key]: selectObject.value})}, signal);
  }, {class: "pdf-button", disabled: true});
  workspace.replaceChildren(pageHeader(title, subtitle, add, pdf), toolbar, loading, notice, error,
    grid);
  const panel = document.querySelector("#day-panel");
  const calendar = document.querySelector("#calendar-dates");
  const dailyList = document.querySelector("#daily-lessons");
  const dailyEmpty = document.querySelector("#daily-empty");
  const dailyDate = document.querySelector("#selected-date");
  const selectObject = select(key);
  let entries = [];
  let active;
  let month;
  let running;
  let requestNumber = 0;
  panel.hidden = true;
  signal.addEventListener("abort", () => running?.abort(), {once: true});

  if (scope !== "self") {
    message(loading, "Загрузка справочника…");
    entries = await choices(group, signal);
    if (signal.aborted) return;
    if (!entries.length) {
      add.hidden = true;
      message(loading, scope === "class" ? "В справочнике пока нет классов" :
        "В справочнике пока нет кабинетов");
      if (editable) toolbar.append(node("a", {class: "control-button", href: "#" + group},
        "Открыть справочник"));
      return;
    }
    fillOptions(selectObject, entries.map((item) => [item.id, item.code]), null);
    if (entries.some((item) => String(item.id) === preferences[key])) {
      selectObject.value = preferences[key];
    }
    toolbar.append(field(scope === "class" ? "Класс" : "Кабинет", selectObject));
    selectObject.addEventListener("change", () => {
      preferences[key] = selectObject.value;
      refresh(preferences.date, null, false);
    });
  }

  function startEdit(id) {
    if (!active) return;
    editLesson({id, scope, classId: scope === "class" ? Number(selectObject.value) : null,
      classroomId: scope === "classroom" ? Number(selectObject.value) : null,
      day: active.day.weekday, slots: active.week.slots, signal,
      onChange: () => refresh(preferences.date, null, false)
    });
  }

  function renderCalendar() {
    if (!active) return;
    const {today, date} = active.week;
    const first = month.slice(0, 7) + "-01";
    document.querySelector("#calendar-month").textContent = formatDate(first, "month");
    const cells = Array.from({length: mondayIndex(first)}, () =>
      node("span", {"aria-hidden": "true"}));
    for (let cursor = first; cursor.slice(0, 7) === first.slice(0, 7); cursor = addDays(cursor, 1)) {
      cells.push(dateButton("calendar-date", cursor, Number(cursor.slice(8)), today, date, choose));
    }
    calendar.replaceChildren(...cells);
  }

  function choose(date, focus) {
    refresh(date, focus, true);
  }

  function draw(focus) {
    const {week, day} = active;
    const showClass = scope === "classroom" || (scope === "self" && profile.role === "TEACHER");
    const code = entries.find((item) => String(item.id) === selectObject.value)?.code;
    const label = scope === "class" ? code + " класс" :
      scope === "classroom" ? "Кабинет " + code :
        profile.student ? profile.student.classCode + " класс" : profile.teacher.fullName;
    subtitle.textContent = label + " · " + formatDate(week.weekStart, "short") + " – " +
      formatDate(week.days[4].date, "short");
    message(notice, week.notice?.message);
    weekHead.replaceChildren(node("tr", {}, node("th", {scope: "col"},
      node("span", {class: "sr-only"}, "Время")),
    week.days.map((item) => node("th", {scope: "col"},
      dateButton("week-day", item.date, SHORT_DAYS[item.weekday - 1] + " " + Number(item.date.slice(8)),
        week.today, week.date, choose)))));
    weekBody.replaceChildren(...week.slots.map((slot) => node("tr", {},
      node("th", {scope: "row", class: "lesson-time"}, slot.startsAt,
        node("span", {}, slot.lessonNumber + " урок")),
      week.days.map((item) => node("td", {}, node("div", {class: "lesson-stack"},
        item.lessons.filter((lesson) => lesson.lessonNumber === slot.lessonNumber)
          .map((lesson) => card(lesson, false, showClass, editable, startEdit))))))));
    dailyDate.textContent = formatDate(day.date, "day");
    dailyList.replaceChildren(...day.lessons.map((lesson) => node("li", {},
      card(lesson, true, showClass, editable, startEdit))));
    dailyEmpty.hidden = !day.message;
    dailyEmpty.textContent = day.message || "";
    panel.setAttribute("aria-label", "Календарь и расписание дня · " + week.schoolTimeZone);
    panel.hidden = false;
    grid.hidden = false;
    add.disabled = false;
    pdf.disabled = false;
    renderCalendar();
    if (focus) document.querySelector("." + focus + '[data-date="' + week.date + '"]')?.focus();
  }

  async function refresh(date, focus, syncMonth) {
    if (signal.aborted) return;
    running?.abort();
    running = new AbortController();
    const local = running;
    const sequence = ++requestNumber;
    if (date) preferences.date = date;
    const query = {scope, date, ...(scope === "self" ? {} : {[key]: selectObject.value})};
    message(loading, "Загрузка расписания…");
    message(error, "");
    active = null;
    grid.hidden = true;
    add.disabled = true;
    pdf.disabled = true;
    dailyDate.textContent = "";
    dailyList.replaceChildren();
    dailyEmpty.hidden = true;
    message(notice, "");
    try {
      const week = await request(endpoint("/api/schedule", {...query, period: "week"}),
        {signal: local.signal});
      const selectedDay = week.days.find((item) => item.date === week.date);
      const [day, freshProfile] = await Promise.all([
        selectedDay || request(endpoint("/api/schedule", {...query, date: week.date, period: "day"}),
          {signal: local.signal}).then((daily) => daily.days[0]),
        profile.role === "STUDENT" ? request("/api/profile", {signal: local.signal}) : profile
      ]);
      if (signal.aborted || sequence !== requestNumber) return;
      if (profile.role === "STUDENT") Object.assign(profile, freshProfile);
      preferences.date = week.date;
      if (!month || syncMonth) month = week.date.slice(0, 7) + "-01";
      active = {week, day};
      draw(focus);
    } catch (failure) {
      if (!signal.aborted && sequence === requestNumber && !local.signal.aborted) {
        showError(error, failure);
        error.append(button("Повторить загрузку", () => refresh(date, focus, syncMonth)));
      }
    } finally {
      if (sequence === requestNumber && !signal.aborted) message(loading, "");
    }
  }

  for (const [id, delta] of [["previous-month", -1], ["next-month", 1]]) {
    document.querySelector("#" + id).onclick = () => {
      if (active) {
        month = addMonths(month, delta);
        renderCalendar();
      }
    };
  }
  for (const [id, delta] of [["previous-day", -1], ["next-day", 1]]) {
    document.querySelector("#" + id).onclick = () => {
      if (preferences.date) choose(addDays(preferences.date, delta));
    };
  }
  await refresh(preferences.date, null, true);
}
