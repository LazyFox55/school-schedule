import {test, expect} from "../fixtures/test.js";
import {createLessonResources, write} from "../helpers/api.js";
import {login, route, switchTheme, workspace} from "../helpers/ui.js";

test("статистика показывает три блока, серый сегмент, тему и обновление нагрузки", async ({page, admin}) => {
  await login(page, "admin");
  await route(page, "Статистика");
  await expect(workspace(page).locator("canvas")).toHaveCount(3);
  const roles = () => page.locator("#role-chart").evaluate((canvas) => {
    const {data} = window.Chart.getChart(canvas);
    return {labels: data.labels, values: data.datasets[0].data, colors: data.datasets[0].backgroundColor};
  });
  const result = await roles();
  expect(result.labels).toEqual(["Ученик", "Учитель", "Администратор", "Без назначенной роли"]);
  expect(result.values).toEqual([1, 1, 1, 3]);
  expect(result.colors[3]).toBe("#94919a");
  await switchTheme(page, "dark");
  expect((await roles()).colors[3]).toBe("#8d8995");
  await expect(workspace(page).getByText("Без назначенной роли:", {exact: false})).toBeVisible();
  const lesson = await createLessonResources(admin);
  await write(admin, "POST", "/api/schedule", lesson.input, 201);
  await route(page, "Расписание");
  await route(page, "Статистика");
  const panel = workspace(page).locator("section").filter({has: page.locator("#teacher-chart")});
  await panel.getByText("Табличное представление").click();
  await expect(panel.getByRole("row").filter({hasText: lesson.instructor.fullName}).locator("td").last())
    .toHaveText("1");
});
