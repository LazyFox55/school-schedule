const KEY = "school-schedule-theme";

export function setupTheme(button, label) {
  function apply(dark) {
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    button.setAttribute(button.getAttribute("role") === "switch" ? "aria-checked" : "aria-pressed",
      String(dark));
    label.textContent = dark ? "Тёмная тема" : "Светлая тема";
    window.dispatchEvent(new Event("theme-change"));
  }
  try {
    apply(localStorage.getItem(KEY) === "dark");
  } catch {
    apply(false);
  }
  button.addEventListener("click", () => {
    const dark = document.documentElement.dataset.theme !== "dark";
    apply(dark);
    try {
      localStorage.setItem(KEY, dark ? "dark" : "light");
    } catch {
      // При отключённом хранилище переключатель меняет тему текущей страницы.
    }
  });
}
