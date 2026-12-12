import {test, expect} from "../fixtures/test.js";
import {createLessonResources, lookup, path, read} from "../helpers/api.js";
import {applyLesson, chooseDate, chooseObject, dialog, login, route, save, selected,
  table, workspace} from "../helpers/ui.js";

const week = "**/api/schedule?*";
const groups = "**/api/subgroups?*";

test("сбой сети показывает ошибку, повторная загрузка восстанавливает расписание", async ({page}) => {
  await login(page, "student");
  await page.route(week, (request) => request.abort("failed"), {times: 1});
  await page.getByRole("button", {name: "Следующий день"}).click();
  await expect(workspace(page).getByRole("alert")).toContainText("Не удалось связаться");
  await workspace(page).getByRole("button", {name: "Повторить загрузку"}).click();
  await expect(page.locator("#week-head .week-day")).toHaveCount(5);
  await expect(page.locator("#week-scroll, .week-scroll")).toBeVisible();
});

test("при быстрой смене даты запоздавший ответ не меняет выбранный день", async ({page}) => {
  await login(page, "student");
  await chooseDate(page, 1);
  const buttons = page.locator("#calendar-dates .calendar-date");
  const dates = await buttons.evaluateAll((nodes) => nodes.slice(0, 2).map((el) => el.dataset.date));
  let release;
  let entered;
  const gate = new Promise((resolve) => { release = resolve; });
  const held = new Promise((resolve) => { entered = resolve; });
  await page.route(week, async (intercept) => {
    if (new URL(intercept.request().url()).searchParams.get("date") !== dates[0]) {
      await intercept.continue();
      return;
    }
    const response = await intercept.fetch();
    entered();
    await gate;
    await intercept.fulfill({response}).catch(() => {});
  });
  try {
    await page.locator(".calendar-date[data-date='" + dates[0] + "']").click();
    await held;
    await page.locator(".calendar-date[data-date='" + dates[1] + "']").click();
    await expect(selected(page)).toHaveAttribute("data-date", dates[1]);
  } finally {
    release();
    await page.unrouteAll({behavior: "wait"});
  }
  await expect(selected(page)).toHaveAttribute("data-date", dates[1]);
});

for (const entity of ["ученик", "урок"]) {
  test(entity + ": ошибка подгрупп блокирует сохранение, повтор восстанавливает назначение", async ({page, admin}) => {
    const schoolClass = await lookup(admin, "classes", "9А");
    await login(page, "admin");
    if (entity === "ученик") {
      const account = await lookup(admin, "users", "student@example.test", "email");
      const entry = await read(admin, "/api/students/" + account.studentId);
      await route(page, "Ученики");
      await workspace(page).getByLabel("Класс", {exact: true}).selectOption(String(schoolClass.id));
      await workspace(page).getByLabel("Поиск", {exact: true}).fill(entry.fullName);
      await table(page).getByRole("row").filter({hasText: entry.fullName})
        .getByRole("button", {name: /Изменить/}).waitFor();
      await page.route(groups, (request) => request.abort("failed"), {times: 1});
      await table(page).getByRole("row").filter({hasText: entry.fullName})
        .getByRole("button", {name: /Изменить/}).click();
    } else {
      const schedule = await read(admin, path("/api/schedule", {scope: "class", classId: schoolClass.id}));
      const entry = schedule.days[1].lessons.find((item) => item.subgroupNumber === 1);
      await chooseObject(page, "Класс", "9А");
      await page.route(groups, (request) => request.abort("failed"), {times: 1});
      await page.locator("#week-body [data-lesson-id='" + entry.id + "']").click();
    }
    await expect(dialog(page)).toContainText("Не удалось загрузить подгруппы");
    await expect(dialog(page).getByRole("button", {name: "Сохранить"})).toBeDisabled();
    await dialog(page).getByRole("button", {name: "Повторить загрузку подгрупп"}).click();
    await expect(dialog(page).getByLabel("Подгруппа")).toHaveValue("1");
    await expect(dialog(page).getByRole("button", {name: "Сохранить"})).toBeEnabled();
  });
}

test("повторная отправка заблокирована, завершение сохранения не меняет другой раздел", async ({page, admin}) => {
  const {input, schoolClass} = await createLessonResources(admin);
  await login(page, "admin");
  await chooseObject(page, "Класс", schoolClass.code);
  await workspace(page).getByRole("button", {name: "Добавить урок"}).click();
  await applyLesson(page, input);
  let release;
  let entered;
  let writes = 0;
  let reads = 0;
  const held = new Promise((resolve) => { entered = resolve; });
  const gate = new Promise((resolve) => { release = resolve; });
  await page.route("**/api/schedule**", async (intercept) => {
    const request = intercept.request();
    if (request.method() === "GET") reads++;
    if (request.method() !== "POST") {
      await intercept.continue();
      return;
    }
    writes++;
    const response = await intercept.fetch();
    expect(response.status()).toBe(201);
    entered();
    await gate;
    await intercept.fulfill({response});
  });
  try {
    await save(page);
    await held;
    await expect(dialog(page).getByRole("button", {name: "Сохранить"})).toBeDisabled();
    await page.keyboard.press("Enter");
    await page.evaluate(() => { location.hash = "teachers"; });
    await expect(workspace(page).getByRole("heading", {name: "Учителя"})).toBeVisible();
    await expect(dialog(page)).not.toBeVisible();
  } finally {
    release();
    await page.unrouteAll({behavior: "wait"});
  }
  expect(writes).toBe(1);
  expect(reads).toBe(0);
  await expect(workspace(page).getByRole("heading", {name: "Учителя"})).toBeVisible();
  expect((await read(admin, path("/api/schedule", {scope: "class", classId: schoolClass.id})))
    .days.flatMap((day) => day.lessons)).toHaveLength(1);
});
