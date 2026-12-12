// Календарные даты переводятся через UTC только для арифметики. Источник today - API школы.
const formatters = new Map();

function calendarDate(iso) {
  const [year, month, day] = iso.split("-").map(Number);
  const date = new Date(0);
  date.setUTCFullYear(year, month - 1, day);
  return date;
}

function toIso(date) {
  return [String(date.getUTCFullYear()).padStart(4, "0"),
    String(date.getUTCMonth() + 1).padStart(2, "0"),
    String(date.getUTCDate()).padStart(2, "0")].join("-");
}

export function addDays(iso, change) {
  const date = calendarDate(iso);
  date.setUTCDate(date.getUTCDate() + change);
  return toIso(date);
}

export function addMonths(iso, change) {
  const date = calendarDate(iso);
  date.setUTCDate(1);
  date.setUTCMonth(date.getUTCMonth() + change);
  return toIso(date);
}

export function mondayIndex(iso) {
  return (calendarDate(iso).getUTCDay() + 6) % 7;
}

export function formatDate(iso, style) {
  if (!formatters.has(style)) {
    const formats = {
      month: {month: "long", year: "numeric"},
      day: {weekday: "long", day: "numeric", month: "long"},
      short: {day: "numeric", month: "long"}
    };
    formatters.set(style, new Intl.DateTimeFormat("ru-RU", {...formats[style], timeZone: "UTC"}));
  }
  return formatters.get(style).format(calendarDate(iso));
}

export const DAYS = ["Понедельник", "Вторник", "Среда", "Четверг", "Пятница"];
