import {randomUUID} from "node:crypto";
import {test, expect} from "../fixtures/test.js";
import {email, password, loginApi, lookup, write} from "../helpers/api.js";
import {login, profile, workspace} from "../helpers/ui.js";

test("регистрация, дубликат, ожидание и вход после подтверждения", async ({page, admin}) => {
  const secret = randomUUID();
  await page.goto("/register.html");
  await page.locator("#email").fill("некорректный адрес");
  await page.locator("#password").fill(secret);
  await page.getByRole("button", {name: "Подать заявку", exact: true}).click();
  await expect(page).toHaveURL(/register/);
  expect(await page.locator("#email").evaluate((element) => element.validity.valid)).toBe(false);
  await page.locator("#email").fill("new-pupil@example.test");
  await page.getByRole("button", {name: "Подать заявку", exact: true}).click();
  await expect(page).toHaveURL(/pending/);
  await page.goto("/register.html");
  await page.locator("#email").fill("NEW-PUPIL@example.test");
  await page.locator("#password").fill(secret);
  await page.getByRole("button", {name: "Подать заявку", exact: true}).click();
  await expect(page.locator("#form-error")).toContainText("уже используется");
  await page.goto("/login.html");
  await page.locator("#email").fill("new-pupil@example.test");
  await page.locator("#password").fill(secret);
  await page.getByRole("button", {name: "Войти", exact: true}).click();
  await expect(page).toHaveURL(/pending/);
  const account = await lookup(admin, "users", "new-pupil@example.test", "email");
  await write(admin, "PATCH", "/api/users/" + account.id,
    {status: "ACTIVE", role: "ADMIN", studentId: null, teacherId: null}, 200);
  await login(page, "new-pupil", secret);
  await profile(page);
  await expect(workspace(page)).toContainText("new-pupil@example.test");
  await workspace(page).getByRole("button", {name: "Выйти"}).click();
  await expect(page).toHaveURL(/login\.html\?notice=logout/);
  await page.goto("/signed-in.html");
  await expect(page).toHaveURL(/login\.html/);
});

test("неверный пароль и смена пароля с отзывом второй сессии", async ({page, playwright, baseURL}) => {
  await page.goto("/login.html");
  await page.locator("#email").fill(email("student"));
  await page.locator("#password").fill(randomUUID());
  await page.getByRole("button", {name: "Войти", exact: true}).click();
  await expect(page.locator("#form-error")).toContainText("Неверный адрес");
  const old = await playwright.request.newContext({baseURL});
  try {
    await loginApi(old, "student");
    await login(page, "student");
    await profile(page);
    const fresh = randomUUID();
    await workspace(page).getByLabel("Текущий пароль", {exact: true}).fill(password("student"));
    await workspace(page).getByLabel("Новый пароль", {exact: true}).fill(fresh);
    await workspace(page).getByLabel("Подтверждение нового пароля").fill(randomUUID());
    await workspace(page).getByRole("button", {name: "Сменить пароль"}).click();
    await expect(workspace(page).getByRole("form", {name: "Смена пароля"}).getByRole("alert"))
      .toContainText("не совпадают");
    await workspace(page).getByLabel("Подтверждение нового пароля").fill(fresh);
    await workspace(page).getByRole("button", {name: "Сменить пароль"}).click();
    await expect(page).toHaveURL(/notice=password/);
    expect((await old.get("/api/profile")).status()).toBe(401);
    await login(page, "student", fresh);
  } finally {
    await old.dispose();
  }
});
