import {readFile} from "node:fs/promises";
import {test, expect} from "../fixtures/test.js";
import {chooseDate, dialog, login, workspace} from "../helpers/ui.js";

for (const [role, period] of [["student", "дня"], ["teacher", "недели"], ["admin", "дня"]]) {
  test(role + ": скачивание PDF " + period + " и защищённая страница автора", async ({page}) => {
    await login(page, role);
    const date = await chooseDate(page, 1);
    await workspace(page).getByRole("button", {name: "Скачать PDF"}).click();
    const downloaded = page.waitForEvent("download");
    await dialog(page).getByRole("button", {name: period === "дня" ? "Расписание выбранного дня" : "Расписание выбранной недели"}).click();
    const file = await downloaded;
    expect(file.suggestedFilename()).toBe("schedule-" + date + ".pdf");
    expect(await file.failure()).toBeNull();
    const bytes = await readFile(await file.path());
    expect(bytes.subarray(0, 5).toString()).toBe("%PDF-");
    expect(bytes.length).toBeGreaterThan(1000);
    await dialog(page).getByRole("button", {name: "Готово"}).click();
    await page.getByRole("link", {name: "Об авторе"}).click();
    await expect(page).toHaveURL(/\/about\.html$/);
    await expect(workspace(page)).toContainText("Жданова Милана Алексеевна");
    await expect(workspace(page)).toContainText("Плановое завершение");
    await workspace(page).getByRole("link", {name: "К расписанию"}).click();
    await expect(page).toHaveURL(/\/signed-in\.html/);
  });
}
