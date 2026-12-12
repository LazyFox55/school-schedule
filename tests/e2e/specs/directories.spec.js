import {test, expect} from "../fixtures/test.js";
import {lookup, read, write} from "../helpers/api.js";
import {dialog, login, route, save, table, workspace} from "../helpers/ui.js";

const lists = [
  ["Ученики", "fullName", "Глеб Соснов Тестовый", "Глеб Лесной Тестовый"],
  ["Учителя", "fullName", "Пётр Соснов Тестовый", "Пётр Лесной Тестовый"],
  ["Классы", "code", "12А", "12Б"],
  ["Предметы", "name", "Пробная ботаника", "Прикладная ботаника"],
  ["Кабинеты", "code", "201", "202"]
];
async function find(page, value) {
  await workspace(page).getByLabel("Поиск", {exact: true}).fill(value);
  return table(page).getByRole("row").filter({hasText: value});
}
for (const [title, key, initial, changed] of lists) {
  test(title + ": добавить, найти, изменить и удалить запись", async ({page}) => {
    await login(page, "admin");
    await route(page, title);
    await workspace(page).getByRole("button", {name: "Добавить", exact: true}).click();
    await dialog(page).locator("input[name=" + key + "]").fill(initial);
    if (title === "Ученики") await dialog(page).getByLabel("Класс", {exact: true}).selectOption({label: "9А"});
    await save(page);
    await expect(dialog(page)).not.toBeVisible();
    const row = await find(page, initial);
    await expect(row).toHaveCount(1);
    await row.getByRole("button", {name: /Изменить/}).click();
    await dialog(page).locator("input[name=" + key + "]").fill(changed);
    await save(page);
    await expect(dialog(page)).not.toBeVisible();
    const newRow = await find(page, changed);
    await expect(newRow).toHaveCount(1);
    const remove = newRow.getByRole("button", {name: /Удалить/});
    await remove.click();
    await expect(dialog(page)).toBeVisible();
    await page.keyboard.press("Escape");
    await expect(dialog(page)).not.toBeVisible();
    await expect(remove).toBeFocused();
    await remove.click();
    await dialog(page).getByRole("button", {name: "Удалить", exact: true}).click();
    await expect(newRow).toHaveCount(0);
    await expect(workspace(page)).toContainText("Записей нет");
  });
}

test("ученики: фильтры, сортировка, пагинация и перевод с явным назначением", async ({page, admin}) => {
  const room = await write(admin, "POST", "/api/classes", {code: "12А"}, 201);
  const account = await lookup(admin, "users", "student@example.test", "email");
  const pupil = await read(admin, "/api/students/" + account.studentId);
  await login(page, "admin");
  await route(page, "Ученики");
  await workspace(page).getByRole("button", {name: "Далее", exact: true}).click();
  await expect(workspace(page).locator(".pagination")).toContainText("Страница 2");
  await workspace(page).getByLabel("Класс", {exact: true}).selectOption({label: "9А"});
  await expect(workspace(page).locator(".pagination")).toContainText("Записей: 20");
  await workspace(page).getByLabel("Подгруппа", {exact: true}).selectOption("1");
  await expect(workspace(page).locator(".pagination")).toContainText("Записей: 10");
  const firstName = await table(page).locator("tr td:first-child").first().innerText();
  await workspace(page).getByLabel("Сортировка").selectOption("fullName,desc");
  await expect(table(page).locator("tr td:first-child").first()).not.toHaveText(firstName);
  const row = await find(page, pupil.fullName);
  await row.getByRole("button", {name: /Изменить/}).click();
  await dialog(page).getByLabel("Класс", {exact: true}).selectOption({label: "12А"});
  await expect(dialog(page).getByRole("button", {name: "Сохранить"})).toBeDisabled();
  await expect(dialog(page).getByLabel("Подгруппа")).toHaveValue("unset");
  await dialog(page).getByLabel("Подгруппа").selectOption("");
  await save(page);
  await expect(dialog(page)).not.toBeVisible();
  expect(await read(admin, "/api/students/" + pupil.id)).toMatchObject({
    classId: room.id, subgroupNumber: null
  });
});

test("класс: создание и отключение пары подгрупп", async ({page, admin}) => {
  await write(admin, "POST", "/api/classes", {code: "12А"}, 201);
  await login(page, "admin");
  await route(page, "Классы");
  const row = await find(page, "12А");
  await row.getByRole("button", {name: "Подгруппы класса 12А"}).click();
  await dialog(page).getByRole("button", {name: "Включить подгруппы"}).click();
  await expect(row).toContainText("Подгруппы 1 и 2");
  await row.getByRole("button", {name: "Подгруппы класса 12А"}).click();
  await dialog(page).getByRole("button", {name: "Отключить подгруппы"}).click();
  await expect(row.locator("td").nth(1)).toHaveText("Нет");
});
