import {test, expect} from "../fixtures/test.js";
import {csrf, lookup, path, read, write} from "../helpers/api.js";
import {login, profile, route, table, workspace} from "../helpers/ui.js";

test("гость, ученик и учитель получают только разрешённые представления и области API", async ({page}) => {
  await page.goto("/about.html");
  await expect(page).toHaveURL(/login\.html/);
  expect((await page.request.get("/api/statistics")).status()).toBe(401);
  await login(page, "student");
  await page.goto("/signed-in.html#accounts");
  await expect(page).toHaveURL(/#schedule$/);
  for (const resource of ["/api/students", "/api/users", "/api/statistics",
    "/api/schedule?scope=class&classId=1", "/api/schedule/pdf?scope=class&classId=1",
    "/api/schedule?scope=classroom&classroomId=1", "/api/schedule/pdf?scope=classroom&classroomId=1"]) {
    expect((await page.request.get(resource)).status(), resource).toBe(403);
  }
  expect((await page.request.get("/api/schedule?scope=self&studentId=1")).status()).toBe(400);
  const csp = (await page.request.get("/signed-in.html")).headers()["content-security-policy"];
  expect(csp).toContain("script-src 'self'");
  expect(csp).not.toContain("'unsafe-eval'");
  expect(await page.evaluate(() => Object.keys(localStorage).filter((k) =>
    k !== "school-schedule-theme"))).toEqual([]);
  await profile(page);
  await workspace(page).getByRole("button", {name: "Выйти"}).click();
  await expect(page).toHaveURL(/notice=logout/);
  await login(page, "teacher");
  expect((await page.request.get("/api/users")).status()).toBe(403);
  expect((await page.request.post("/api/schedule", {data: {}, headers: await csrf(page.request)}))
    .status()).toBe(403);
});

test("нарушенный формат сортировки отклоняется, апострофы и разметка отображаются как текст", async ({page, admin}) => {
  const subject = "Кружок О'Нил 100%_! <b>текст</b>";
  const teacher = "О'Нил <i>Имя</i>";
  await write(admin, "POST", "/api/subjects", {name: subject}, 201);
  await write(admin, "POST", "/api/teachers", {fullName: teacher}, 201);
  const matches = await read(admin, path("/api/subjects", {q: "100%_!"}));
  expect(matches.items.map((row) => row.name)).toEqual([subject]);
  const malformed = await admin.get(path("/api/subjects", {sort: "name,неизвестно"}));
  expect(malformed.status()).toBe(400);
  expect(await malformed.json()).toMatchObject({code: "INVALID_QUERY"});
  await login(page, "admin");
  await route(page, "Предметы");
  await workspace(page).getByLabel("Поиск", {exact: true}).fill("100%_!");
  await expect(table(page)).toContainText(subject);
  await expect(table(page).locator("b")).toHaveCount(0);
  await route(page, "Учителя");
  await workspace(page).getByLabel("Поиск", {exact: true}).fill("О'Нил");
  await expect(table(page)).toContainText(teacher);
  await expect(table(page).locator("i")).toHaveCount(0);
});

test("отозванная блокировкой сессия очищает расписание и возвращает на вход", async ({page, admin}) => {
  await login(page, "student");
  const account = await lookup(admin, "users", "student@example.test", "email");
  await write(admin, "PATCH", "/api/users/" + account.id,
    {status: "BLOCKED", role: "STUDENT", studentId: account.studentId, teacherId: null}, 200);
  const concurrent = Promise.all([page.request.get("/api/profile"), page.request.get("/api/profile")]);
  await page.getByRole("link", {name: /Личный кабинет/}).click();
  for (const response of await concurrent) expect(response.status()).toBe(401);
  await expect(page).toHaveURL(/notice=expired/);
  await expect(page.locator(".lesson-card")).toHaveCount(0);
  await page.goto("/signed-in.html");
  await expect(page).toHaveURL(/login\.html/);
});
