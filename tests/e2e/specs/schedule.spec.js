import {test, expect} from "../fixtures/test.js";
import {createLessonResources, lookup, path, read, write} from "../helpers/api.js";
import {applyLesson, chooseObject, dialog, login, save, workspace} from "../helpers/ui.js";

const add = (page) => workspace(page).getByRole("button", {name: "Добавить урок"});
const card = (page, id) => page.locator("#week-body [data-lesson-id='" + id + "']");
const dayInput = (page) => dialog(page).getByLabel("День недели");
const slotInput = (page) => dialog(page).getByLabel("Номер урока");

test("администратор подбирает свободный слот, переносит и удаляет урок", async ({page, admin}) => {
  const {input, schoolClass, instructor} = await createLessonResources(admin);
  const nine = await lookup(admin, "classes", "9А");
  const stats = await read(admin, "/api/statistics");
  expect(stats.teacherLoad.find((item) => item.teacherId === instructor.id).lessonsPerWeek).toBe(0);
  await login(page, "admin");
  await chooseObject(page, "Класс", schoolClass.code);
  await add(page).click();
  await applyLesson(page, input);
  await dialog(page).getByRole("button", {name: "Подобрать время и кабинет"}).click();
  const choice = dialog(page).locator(".options-table tr").filter({hasText: "201"}).first();
  await choice.getByRole("button", {name: "Выбрать"}).click();
  await expect(dialog(page).getByRole("status")).toContainText("Выбрано");
  await save(page);
  await expect(dialog(page)).not.toBeVisible();
  let view = await read(admin, path("/api/schedule", {scope: "class", classId: schoolClass.id}));
  const ids = view.days.flatMap((day) => day.lessons);
  expect(ids).toHaveLength(1);
  const id = ids[0].id;
  await card(page, id).click();
  await dayInput(page).selectOption("5");
  await slotInput(page).selectOption("6");
  await save(page);
  await expect(dialog(page)).not.toBeVisible();
  expect(await read(admin, "/api/schedule/" + id)).toMatchObject({weekday: 5, lessonNumber: 6, version: 1});
  await card(page, id).click();
  await dialog(page).getByRole("button", {name: "Удалить урок", exact: true}).click();
  await expect(dialog(page)).toContainText("для всех недель");
  await dialog(page).getByRole("button", {name: "Подтвердить удаление"}).click();
  await expect(card(page, id)).toHaveCount(0);
  expect((await admin.get("/api/schedule/" + id)).status()).toBe(404);
  view = await read(admin, path("/api/schedule", {scope: "class", classId: nine.id}));
  expect(view.days[4].lessons.some((item) => item.lessonNumber === 6)).toBe(false);
});

test("девять вариантов демоподбора, конфликт и обработка устаревшей версии", async ({page, admin}) => {
  const nine = await lookup(admin, "classes", "9А");
  const teacherAccount = await lookup(admin, "users", "teacher@example.test", "email");
  const original = await read(admin, path("/api/schedule", {scope: "class", classId: nine.id}));
  const designated = original.days.flatMap((day) => day.lessons)
    .find((lesson) => lesson.teacherId === teacherAccount.teacherId);
  const subjectId = designated?.subjectId ?? (await lookup(admin, "subjects", "Английский язык", "name")).id;
  const lesson = original.days[0].lessons[0];
  const target = Object.fromEntries(["weekday", "lessonNumber", "classId", "subgroupNumber",
    "subjectId", "teacherId", "classroomId"].map((key) => [key, lesson[key]]));
  await login(page, "admin");
  await chooseObject(page, "Класс", "9А");
  await add(page).click();
  await applyLesson(page, target);
  await save(page);
  await expect(dialog(page).getByRole("alert")).toContainText("Конфликт расписания");
  await expect(dialog(page).getByRole("alert").locator("li")).toHaveCount(3);
  await dialog(page).getByLabel("Предмет").selectOption(String(subjectId));
  await dialog(page).getByLabel("Учитель").selectOption(String(teacherAccount.teacherId));
  await dialog(page).getByRole("button", {name: "Подобрать время и кабинет"}).click();
  await expect(dialog(page).locator(".options-table tbody tr")).toHaveCount(9);
  await dialog(page).locator(".options-table tbody tr").first().getByRole("button", {name: "Выбрать"}).click();
  await save(page);
  await expect(dialog(page)).not.toBeVisible();
  const current = await read(admin, path("/api/schedule", {scope: "class", classId: nine.id}));
  const created = current.days[4].lessons.find((item) => item.lessonNumber === 6);
  await card(page, created.id).click();
  await expect(dialog(page).getByLabel("Кабинет", {exact: true})).toHaveValue(String(created.classroomId));
  const reserved = await lookup(admin, "classrooms", "123");
  await write(admin, "PUT", "/api/schedule/" + created.id, {weekday: 5, lessonNumber: 6,
    classId: nine.id, subgroupNumber: null, subjectId, teacherId: created.teacherId,
    classroomId: reserved.id, expectedVersion: 0}, 200);
  await save(page);
  await expect(dialog(page).getByRole("alert")).toContainText("Урок изменён другим запросом");
  await expect(dialog(page).getByRole("button", {name: "Сохранить"})).toBeDisabled();
  await dialog(page).getByRole("button", {name: "Загрузить актуальную карточку"}).click();
  await expect(dialog(page).getByLabel("Кабинет", {exact: true})).toHaveValue(String(reserved.id));
});
