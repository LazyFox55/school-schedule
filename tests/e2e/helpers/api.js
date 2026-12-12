import {expect} from "@playwright/test";

export const email = (role) => role + "@example.test";
export const password = (role) => process.env["DEMO_" + role.toUpperCase() + "_PASSWORD"];
export const path = (p, query = {}) => p + "?" + new URLSearchParams(query);

export async function csrf(context) {
  const response = await context.get("/api/auth/csrf");
  expect(response.status()).toBe(200);
  const credentials = await response.json();
  return {[credentials.headerName]: credentials.token};
}

export async function write(context, method, url, data, status) {
  const response = await context.fetch(url, {method, data, headers: await csrf(context)});
  expect(response.status(), method + " " + url).toBe(status);
  return status === 204 ? null : response.json();
}

export async function loginApi(context, role, secret = password(role)) {
  await write(context, "POST", "/api/auth/login", {email: email(role), password: secret}, 204);
  await csrf(context);
}

export async function read(context, url) {
  const response = await context.get(url);
  expect(response.status(), url).toBe(200);
  return response.json();
}

export async function lookup(context, group, name, key = "code") {
  const result = await read(context, path("/api/" + group, {q: name}));
  const entry = result.items.find((item) => item[key] === name);
  expect(entry, group + ": " + name).toBeDefined();
  return entry;
}

export async function createLessonResources(admin) {
  const [schoolClass, instructor, room, subject] = await Promise.all([
    write(admin, "POST", "/api/classes", {code: "12А"}, 201),
    write(admin, "POST", "/api/teachers", {fullName: "Марина Лесная Тестовая"}, 201),
    write(admin, "POST", "/api/classrooms", {code: "201"}, 201),
    lookup(admin, "subjects", "Математика", "name")
  ]);
  return {schoolClass, instructor, room, subject, input: {weekday: 1, lessonNumber: 1,
    classId: schoolClass.id, subgroupNumber: null, teacherId: instructor.id,
    classroomId: room.id, subjectId: subject.id}};
}
