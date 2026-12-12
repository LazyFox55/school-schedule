import {busy, button, feedback, field, message, node, pageHeader, ROLE_LABEL, showError,
  subgroupLabel} from "./components.js";
import {request} from "./http.js";

export function showProfile({workspace, profile, exit}) {
  const details = [["Электронная почта", profile.email], ["Роль", ROLE_LABEL[profile.role]]];
  if (profile.student) details.unshift(["ФИО", profile.student.fullName]);
  if (profile.teacher) details.unshift(["ФИО", profile.teacher.fullName]);
  if (profile.student) details.push(["Класс", profile.student.classCode],
    ["Подгруппа", subgroupLabel(profile.student.subgroupNumber)]);
  const error = feedback("alert");
  error.classList.add("feedback--error");
  const logoutError = feedback("alert");
  logoutError.classList.add("feedback--error");
  const logout = button("Выйти", () => busy(logout, async () => {
    message(logoutError, "");
    try {
      await request("/api/auth/logout", {method: "POST"});
      exit("logout");
    } catch (failure) {
      showError(logoutError, failure);
    }
  }));
  function password(name, autocomplete) {
    return node("input", {class: "control", type: "password", required: true,
      name, autocomplete});
  }
  const current = password("currentPassword", "current-password");
  const next = password("newPassword", "new-password");
  const confirmation = password("confirmation", "new-password");
  const submit = button("Сменить пароль", null, {type: "submit",
    class: "control-button primary-button"});
  const form = node("form", {class: "password-form", "aria-label": "Смена пароля"},
    field("Текущий пароль", current), field("Новый пароль", next),
    field("Подтверждение нового пароля", confirmation), error, submit);
  form.addEventListener("submit", (event) => {
    event.preventDefault();
    busy(submit, async () => {
      message(error, "");
      if (next.value !== confirmation.value) {
        message(error, "Новый пароль и подтверждение не совпадают");
        confirmation.focus();
        return;
      }
      try {
        await request("/api/profile/password", {method: "POST",
          data: {currentPassword: current.value, newPassword: next.value}});
        form.reset();
        exit("password");
      } catch (failure) {
        showError(error, failure);
      }
    });
  });
  workspace.replaceChildren(pageHeader("Личный кабинет", null, logout), logoutError,
    node("dl", {class: "profile-details"}, details.flatMap(([label, value]) =>
      [node("dt", {}, label), node("dd", {}, value)])),
    node("h2", {}, "Смена пароля"), form);
}
