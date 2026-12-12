import {test, expect} from "../fixtures/test.js";
import {login, route, switchTheme, workspace} from "../helpers/ui.js";

const widths = [1440, 1280, 1024, 768, 390];

async function layout(page, width) {
  await page.setViewportSize({width, height: 1000});
  await expect.poll(() => page.evaluate(() => {
    const shell = document.querySelector(".app-layout").getBoundingClientRect();
    const menu = document.querySelector(".sidebar").getBoundingClientRect();
    const main = document.querySelector(".workspace").getBoundingClientRect();
    return {
      pageFits: document.documentElement.scrollWidth <= innerWidth + 1,
      mainFits: main.right <= shell.right + 1,
      menuClear: menu.right <= main.left + 1 || menu.bottom <= main.top + 1
    };
  })).toEqual({pageFits: true, mainFits: true, menuClear: true});
}
for (const theme of ["light", "dark"]) {
  test("расписание, статистика и автор на пяти ширинах: " + theme, async ({page}, info) => {
    await login(page, "admin");
    await switchTheme(page, theme);
    for (const width of widths) await layout(page, width);
    expect(await page.locator(".week-scroll").evaluate((block) =>
      block.scrollWidth > block.clientWidth)).toBe(true);
    if (theme === "dark") {
      const screenshot = info.outputPath("responsive.png");
      await page.screenshot({path: screenshot});
      await info.attach("Мобильное расписание, 390 px", {path: screenshot, contentType: "image/png"});
    }
    await route(page, "Статистика");
    await expect(workspace(page).locator("canvas")).toHaveCount(3);
    for (const width of widths) await layout(page, width);
    await page.getByRole("link", {name: "Об авторе"}).click();
    await expect(workspace(page).getByRole("heading", {name: "Об авторе"})).toBeVisible();
    for (const width of widths) await layout(page, width);
    await page.reload();
    await expect(page.locator("html")).toHaveAttribute("data-theme", theme);
  });
}
