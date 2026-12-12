import {test, expect} from "../fixtures/test.js";
import {lookup, write} from "../helpers/api.js";
import {dialog, login, route, save, table, workspace} from "../helpers/ui.js";

test("администратор подтверждает заявку, связывает профиль, блокирует и разблокирует", async ({page, admin}) => {
  const schoolClass = await lookup(admin, "classes", "9А");
  const pupil = await write(admin, "POST", "/api/students",
    {fullName: "Елена Соснова Тестовая", classId: schoolClass.id, subgroupNumber: null}, 201);
  await login(page, "admin");
  await route(page, "Аккаунты");
  await workspace(page).getByLabel("Поиск", {exact: true}).fill("pending1");
  const row = table(page).getByRole("row").filter({hasText: "pending1@example.test"});
  await expect(row).toContainText("Ожидает подтверждения");
  await row.getByRole("button", {name: /Подтвердить/}).click();
  await dialog(page).getByLabel("Роль", {exact: true}).selectOption("STUDENT");
  await dialog(page).getByLabel("Поиск профиля").fill(pupil.fullName);
  await dialog(page).getByLabel("Ученик", {exact: true}).selectOption(String(pupil.id));
  await save(page);
  await expect(row).toContainText(pupil.fullName);
  await expect(row).toContainText("Активен");
  await row.getByRole("button", {name: /Заблокировать/}).click();
  await save(page);
  await expect(row).toContainText("Заблокирован");
  await row.getByRole("button", {name: /Разблокировать/}).click();
  await save(page);
  await expect(row).toContainText("Активен");
});
