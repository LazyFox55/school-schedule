import {test, expect} from "../fixtures/test.js";
import {chooseDate, chooseObject, login, route, workspace} from "../helpers/ui.js";

test("учитель видит собственные уроки, обе подгруппы класса и занятость кабинета", async ({page}) => {
  await login(page, "teacher");
  await expect(page.locator("#week-body .lesson-card")).toHaveCount(26);
  await expect(workspace(page).getByRole("button", {name: "Добавить урок"})).toHaveCount(0);
  await route(page, "Расписание классов");
  await chooseObject(page, "Класс", "9А");
  await chooseDate(page, 1);
  const parallel = page.locator("#week-body tr").last().locator("td").nth(1);
  await expect(parallel.locator(".lesson-card")).toHaveCount(2);
  await expect(parallel).toContainText("Подгруппа 1");
  await expect(parallel).toContainText("Подгруппа 2");
  await expect(parallel.getByRole("button")).toHaveCount(0);
  await route(page, "Занятость кабинетов");
  await chooseObject(page, "Кабинет", "117");
  await expect(page.locator("#week-body .lesson-card").first()).toContainText("Каб. 117");
});
