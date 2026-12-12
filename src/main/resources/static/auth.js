import {request} from "./ui/http.js";
import {setupTheme} from "./ui/theme.js";

setupTheme(document.querySelector("#theme-toggle"), document.querySelector("#theme-label"));
const form = document.querySelector("form[data-action]");
const notices = {
  expired: "Сессия завершена. Войдите снова",
  password: "Пароль изменён. Войдите с новым паролем",
  logout: "Вы вышли из аккаунта"
};
const notice = notices[new URLSearchParams(location.search).get("notice")];
if (form?.dataset.action === "login" && typeof notice === "string") {
  const panel = document.createElement("p");
  panel.className = "auth-notice";
  panel.setAttribute("role", "status");
  panel.textContent = notice;
  form.before(panel);
}
if (form) {
  const message = form.querySelector("#form-error");
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    const button = form.querySelector("button[type=submit]");
    if (button.disabled) return;
    button.disabled = true;
    form.setAttribute("aria-busy", "true");
    message.hidden = true;
    const values = new FormData(form);
    const action = form.dataset.action;
    try {
      await request("/api/auth/" + action, {method: "POST", publicRequest: true,
        data: {email: values.get("email"), password: values.get("password")}});
      form.reset();
      location.replace(action === "register" ? "/pending.html" : "/signed-in.html");
    } catch (error) {
      if (error.code === "ACCOUNT_PENDING") {
        form.reset();
        location.replace("/pending.html");
      } else {
        message.textContent = error.fields?.[0]?.message || error.message;
        message.hidden = false;
      }
    } finally {
      button.disabled = false;
      form.removeAttribute("aria-busy");
    }
  });
}
