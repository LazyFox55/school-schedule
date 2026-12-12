import {expect} from "@playwright/test";
import {email, password} from "./api.js";

export const workspace = (page) => page.locator("#workspace");
export const dialog = (page) => page.getByRole("dialog");
export const table = (page) => workspace(page).locator("tbody");
export const selected = (page) => page.locator("#week-head .is-selected");
export const route = async (page, label) => {
  await page.getByRole("navigation", {name: "Основное меню"}).getByRole("link", {name: label, exact: true}).click();
  await expect(workspace(page).getByRole("heading", {name: label, exact: true})).toBeVisible();
};
export async function login(page, role, secret = password(role)) {
  await page.goto("/login.html");
  await page.getByLabel("Электронная почта").fill(email(role));
  await page.getByLabel("Пароль", {exact: true}).fill(secret);
  await page.getByRole("button", {name: "Войти", exact: true}).click();
  await expect(page).toHaveURL(/\/signed-in\.html/);
  await expect(page.locator("#week-head .week-day").first()).toBeVisible();
}
export async function profile(page) {
  await page.getByRole("link", {name: /Личный кабинет/}).click();
  await expect(workspace(page).getByRole("heading", {name: "Личный кабинет"})).toBeVisible();
}
export async function chooseDate(page, index) {
  const control = page.locator("#week-head .week-day").nth(index);
  const date = await control.getAttribute("data-date");
  await control.click();
  await expect(selected(page)).toHaveAttribute("data-date", date);
  return date;
}
export async function switchTheme(page, theme) {
  const document = page.locator("html");
  if (await document.getAttribute("data-theme") !== theme) {
    await page.locator("#theme-switch").click();
  }
  await expect(document).toHaveAttribute("data-theme", theme);
}
export async function chooseObject(page, name, label) {
  await workspace(page).getByLabel(name, {exact: true}).selectOption({label});
  await expect(workspace(page).locator(".page-header p")).toContainText(label);
}
export async function save(page) {
  await dialog(page).getByRole("button", {name: "Сохранить", exact: true}).click();
}
export async function applyLesson(page, input) {
  for (const key of ["classId", "subjectId", "teacherId", "classroomId", "weekday", "lessonNumber"]) {
    await dialog(page).locator("select[name=" + key + "]").selectOption(String(input[key]));
  }
}
