"use strict";

const subjects = {
  math: { name: "Математика", short: "Математика", teacher: "Иванова Анна Андреевна" },
  english: { name: "Английский язык", short: "Английский", teacher: "Петрова Елена Викторовна" },
  history: { name: "История", short: "История", teacher: "Волков Игорь Павлович" },
  biology: { name: "Биология", short: "Биология", teacher: "Орлова Мария Игоревна" },
  russian: { name: "Русский язык", short: "Русский яз.", teacher: "Соколова Алина Валерьевна" },
};

const bells = [
  ["08:30", "09:15"],
  ["09:25", "10:10"],
  ["10:20", "11:05"],
  ["11:15", "12:00"],
  ["12:10", "12:55"],
  ["13:05", "13:50"],
];

const lessonsByWeekday = [
  {
    1: [["math", 201]], 2: [["history", 202]], 3: [["russian", 203]],
    4: [["english", 204]], 5: [["biology", 205]],
  },
  {
    1: [["english", 202]], 2: [["biology", 203]], 3: [["math", 204]],
    4: [["history", 205]], 5: [["russian", 206]],
    6: [["english", 207, 1], ["english", 209, 2, "Смирнова Ольга Сергеевна"]],
  },
  {
    1: [["history", 203]], 2: [["russian", 204]], 3: [["english", 205]],
    4: [["biology", 206]], 5: [["math", 207]],
  },
  {
    1: [["biology", 204]], 2: [["math", 205]], 3: [["history", 206]],
    4: [["russian", 207]], 5: [["english", 208]], 6: [["biology", 201]],
  },
  {
    1: [["russian", 205]], 2: [["english", 206]], 3: [["biology", 207]],
    4: [["math", 208]], 5: [["history", 201]],
  },
  {},
  {},
];

const weekdays = ["Пн", "Вт", "Ср", "Чт", "Пт"];
const monthFormat = new Intl.DateTimeFormat("ru-RU", { month: "long", year: "numeric" });
const dayFormat = new Intl.DateTimeFormat("ru-RU", { weekday: "long", day: "numeric", month: "long" });
const fullDate = new Intl.DateTimeFormat("ru-RU", {
  weekday: "long", day: "numeric", month: "long", year: "numeric",
});
const periodFormat = new Intl.DateTimeFormat("ru-RU", { day: "numeric", month: "long" });

const weekHead = document.querySelector("#week-head");
const weekBody = document.querySelector("#week-body");
const weekPeriod = document.querySelector("#week-period");
const calendarMonth = document.querySelector("#calendar-month");
const calendarDates = document.querySelector("#calendar-dates");
const selectedDateLabel = document.querySelector("#selected-date");
const dailyLessons = document.querySelector("#daily-lessons");
const dailyEmpty = document.querySelector("#daily-empty");
const themeSwitch = document.querySelector("#theme-switch");
const themeLabel = document.querySelector("#theme-label");

const today = new Date();
let selectedDate = new Date(today.getFullYear(), today.getMonth(), today.getDate(), 12);
let visibleMonth = startOfMonth(selectedDate);

function capitalize(text) {
  return text[0].toLocaleUpperCase("ru-RU") + text.slice(1);
}

function dateKey(date) {
  return [date.getFullYear(), date.getMonth() + 1, date.getDate()].join("-");
}

function startOfMonth(date, offset = 0) {
  return new Date(date.getFullYear(), date.getMonth() + offset, 1, 12);
}

function shiftDay(date, offset) {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate() + offset, 12);
}

function weekdayIndex(date) {
  return (date.getDay() + 6) % 7;
}

function lessonsFor(date, period) {
  return lessonsByWeekday[weekdayIndex(date)][period] ?? [];
}

function element(tag, className, content) {
  const node = document.createElement(tag);
  if (className) {
    node.className = className;
  }
  if (content !== undefined) {
    node.textContent = content;
  }
  return node;
}

function dateButton(className, date, label) {
  const button = element("button", className, label);
  const key = dateKey(date);
  const isToday = key === dateKey(today);
  const isSelected = key === dateKey(selectedDate);
  button.type = "button";
  button.dataset.date = key;
  button.setAttribute("aria-label", capitalize(fullDate.format(date)));
  button.setAttribute("aria-pressed", String(isSelected));
  if (isToday) {
    button.setAttribute("aria-current", "date");
  }
  button.classList.toggle("is-today", isToday);
  button.classList.toggle("is-selected", isSelected);
  button.addEventListener("click", () => selectDate(date, button));
  return button;
}

function lessonCard(lesson, period, view) {
  const [subjectId, room, subgroup, alternateTeacher] = lesson;
  const subject = subjects[subjectId];
  const isDaily = view === "day";
  const card = element(isDaily ? "li" : "div", `lesson-card lesson-card--${view}`);
  const heading = element("strong", "lesson-card__subject", isDaily ? subject.name : subject.short);
  const details = element("span", "lesson-card__details");
  const [start, end] = bells[period - 1];
  card.dataset.subject = subjectId;
  card.dataset.room = room;

  if (isDaily) {
    details.append(`${start}–${end} · Каб. ${room}`);
    details.append(element("span", "lesson-card__line", alternateTeacher ?? subject.teacher));
    if (subgroup) {
      details.append(element("span", "lesson-card__line lesson-card__subgroup", `Подгруппа ${subgroup}`));
    }
  } else {
    heading.title = subject.name;
    details.append(element("span", "lesson-card__line", `Каб. ${room}`));
    details.append(`${period} урок`);
    if (subgroup) {
      details.append(element("span", "lesson-card__line lesson-card__subgroup", `Подгруппа ${subgroup}`));
    }
  }

  card.append(heading, details);
  return card;
}

function renderWeek() {
  const monday = shiftDay(selectedDate, -weekdayIndex(selectedDate));
  const friday = shiftDay(monday, 4);
  const dates = weekdays.map((_, index) => shiftDay(monday, index));
  const firstDay = monday.getMonth() === friday.getMonth()
    ? monday.getDate()
    : periodFormat.format(monday);
  const label = `${firstDay}–${periodFormat.format(friday)}`;
  if (weekPeriod.textContent !== label) {
    weekPeriod.textContent = label;
  }

  const headings = element("tr");
  const timeHeading = element("th");
  timeHeading.scope = "col";
  timeHeading.append(element("span", "sr-only", "Время"));
  headings.append(timeHeading);
  dates.forEach((date, index) => {
    const heading = element("th");
    heading.scope = "col";
    heading.append(dateButton("week-day", date, `${weekdays[index]} ${date.getDate()}`));
    headings.append(heading);
  });
  weekHead.replaceChildren(headings);

  const rows = bells.map(([start], index) => {
    const period = index + 1;
    const row = element("tr");
    const time = element("th", "lesson-time", start);
    time.scope = "row";
    time.append(element("span", "", `${period} урок`));
    row.append(time);
    dates.forEach((date) => {
      const cell = element("td");
      cell.dataset.date = dateKey(date);
      const lessons = lessonsFor(date, period);
      if (lessons.length) {
        const stack = element("div", "lesson-stack");
        stack.append(...lessons.map((lesson) => lessonCard(lesson, period, "week")));
        cell.append(stack);
      }
      row.append(cell);
    });
    return row;
  });
  weekBody.replaceChildren(...rows);
}

function renderCalendar() {
  const title = capitalize(monthFormat.format(visibleMonth).replace(/\s*г\.$/u, ""));
  if (calendarMonth.textContent !== title) {
    calendarMonth.textContent = title;
  }

  const firstWeekday = weekdayIndex(visibleMonth);
  const lastDay = shiftDay(startOfMonth(visibleMonth, 1), -1).getDate();
  const dates = Array.from({ length: lastDay }, (_, index) => {
    const date = shiftDay(visibleMonth, index);
    return dateButton("calendar-date", date, date.getDate());
  });
  dates[0].style.gridColumnStart = String(firstWeekday + 1);
  calendarDates.replaceChildren(...dates);
}

function renderDay() {
  selectedDateLabel.textContent = capitalize(dayFormat.format(selectedDate));
  const cards = bells.flatMap((_, index) => {
    const period = index + 1;
    return lessonsFor(selectedDate, period).map((lesson) => lessonCard(lesson, period, "day"));
  });
  dailyLessons.replaceChildren(...cards);
  dailyLessons.hidden = cards.length === 0;
  dailyEmpty.hidden = cards.length !== 0;
}

function selectDate(date, trigger) {
  selectedDate = date;
  visibleMonth = startOfMonth(date);
  renderWeek();
  renderCalendar();
  renderDay();

  // После обновления сетки возвращаем фокус на выбранную дату.
  if (trigger) {
    const container = trigger.classList.contains("week-day") ? weekHead : calendarDates;
    container.querySelector(`button[data-date="${dateKey(date)}"]`)?.focus({ preventScroll: true });
  }
}

function setTheme(theme) {
  const isDark = theme === "dark";
  document.documentElement.dataset.theme = theme;
  themeSwitch.setAttribute("aria-checked", String(isDark));
  themeLabel.textContent = isDark ? "Тёмная тема" : "Светлая тема";
}

const themeKey = "school-schedule-theme";
try {
  setTheme(localStorage.getItem(themeKey) === "dark" ? "dark" : "light");
} catch {
  // При недоступном хранилище переключатель работает до перезагрузки.
  setTheme("light");
}

themeSwitch.addEventListener("click", () => {
  const theme = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
  setTheme(theme);
  try {
    localStorage.setItem(themeKey, theme);
  } catch {
    // Выбранная тема уже применена к текущей странице.
  }
});

document.querySelector("#previous-month").addEventListener("click", () => {
  visibleMonth = startOfMonth(visibleMonth, -1);
  renderCalendar();
});
document.querySelector("#next-month").addEventListener("click", () => {
  visibleMonth = startOfMonth(visibleMonth, 1);
  renderCalendar();
});
document.querySelector("#previous-day").addEventListener("click", () => {
  selectDate(shiftDay(selectedDate, -1));
});
document.querySelector("#next-day").addEventListener("click", () => {
  selectDate(shiftDay(selectedDate, 1));
});

selectDate(selectedDate);
