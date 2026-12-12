import {button, closeModal, feedback, message, modal, node, showError} from "./components.js";
import {endpoint, request} from "./http.js";

/** Загружает PDF текущей области, используя выбранную дату календаря. */
export function downloadSchedule(query, signal) {
  modal("Скачать расписание", (body, dialogSignal) => {
    const status = feedback();
    const error = feedback("alert");
    error.classList.add("feedback--error");
    const day = button("Расписание выбранного дня", () => download("day"));
    const week = button("Расписание выбранной недели", () => download("week"));
    async function download(period) {
      if (day.disabled || dialogSignal.aborted) return;
      day.disabled = true;
      week.disabled = true;
      message(error, "");
      message(status, "Готовим файл…");
      try {
        const {blob, disposition} = await request(endpoint("/api/schedule/pdf", {...query, period}),
          {format: "pdf", signal: dialogSignal});
        if (dialogSignal.aborted) return;
        const filename = disposition?.match(/filename="?((?:schedule-)[0-9]{4}-[0-9]{2}-[0-9]{2}\.pdf)"?/i)?.[1]
          || "schedule-" + query.date + ".pdf";
        const url = URL.createObjectURL(blob);
        const link = node("a", {href: url, download: filename});
        body.append(link);
        try {
          link.click();
        } finally {
          link.remove();
          setTimeout(() => URL.revokeObjectURL(url), 1000);
        }
        message(status, "Файл передан браузеру для скачивания");
      } catch (failure) {
        if (!dialogSignal.aborted) {
          message(status, "");
          showError(error, failure);
        }
      } finally {
        if (!dialogSignal.aborted) {
          day.disabled = false;
          week.disabled = false;
        }
      }
    }
    body.append(node("div", {class: "toolbar"}, day, week),
      status, error, button("Готово", closeModal));
  }, signal);
}
