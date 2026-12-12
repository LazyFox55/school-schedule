import {test, expect} from "../fixtures/test.js";
import {lookup, read, write} from "../helpers/api.js";
import {chooseDate, login, profile, selected, workspace} from "../helpers/ui.js";

test("ученик видит общие уроки и свою подгруппу, выбирает выходной и открывает кабинет", async ({page}) => {
  await login(page, "student");
  await expect(page.locator("#week-body .lesson-card")).toHaveCount(29);
  await expect(page.locator("#week-body")).toContainText("Подгруппа 1");
  await expect(page.locator("#week-body")).not.toContainText("Подгруппа 2");
  await expect(page.getByRole("link", {name: "Аккаунты"})).toHaveCount(0);
  await chooseDate(page, 4);
  await page.getByRole("button", {name: "Следующий день"}).click();
  await expect(page.locator("#daily-empty")).toBeVisible();
  await expect(page.locator("#daily-empty")).toHaveText("Занятий нет");
  await page.getByRole("button", {name: "Следующий день"}).click();
  await expect(page.locator("#selected-date")).toContainText("воскресенье");
  await profile(page);
  await expect(workspace(page).locator(".profile-details")).toContainText("9А");
  await expect(workspace(page).locator(".profile-details")).toContainText("Подгруппа 1");
});

test("календарь переключает год, а уведомление сохраняется без подгруппы", async ({page, admin}) => {
  const account = await lookup(admin, "users", "student@example.test", "email");
  const card = await read(admin, "/api/students/" + account.studentId);
  await write(admin, "PUT", "/api/students/" + card.id,
    {fullName: card.fullName, classId: card.classId, subgroupNumber: null}, 200);
  await login(page, "student");
  await chooseDate(page, 1);
  const date = await selected(page).getAttribute("data-date");
  const year = Number(date.slice(0, 4));
  const month = Number(date.slice(5, 7));
  for (let count = 0; count <= 12 - month; count++) {
    await page.getByRole("button", {name: "Следующий месяц"}).click();
  }
  await expect(page.locator("#calendar-month")).toContainText(String(year + 1));
  await expect(selected(page)).toHaveAttribute("data-date", date);
  await expect(workspace(page)).toContainText("Подгруппа не назначена");
  await expect(page.locator("#week-body")).not.toContainText(/Подгруппа [12]/);
  await chooseDate(page, 4);
  await page.getByRole("button", {name: "Следующий день"}).click();
  await expect(page.locator("#daily-empty")).toBeVisible();
  await expect(workspace(page)).toContainText("Подгруппа не назначена");
});
