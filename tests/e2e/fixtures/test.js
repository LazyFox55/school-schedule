import {spawnSync} from "node:child_process";
import {readFileSync} from "node:fs";
import {fileURLToPath} from "node:url";
import {test as base, expect} from "@playwright/test";
import {loginApi} from "../helpers/api.js";

export const test = base.extend({
  resetFixture: [async ({}, use) => {
    const {E2E_COMPOSE_PROJECT: project, E2E_SNAPSHOT: snapshot} = process.env;
    if (!/^stage09playwright[0-9a-f]{10}$/.test(project || "") || !snapshot) {
      throw new Error("Запустите npm test для подготовки отдельной PostgreSQL");
    }
    const result = spawnSync("docker", ["compose", "-p", project, "--profile", "demo", "exec", "-T",
      "postgres-demo", "psql", "-v", "ON_ERROR_STOP=1", "-U", "stage09", "-d", "stage09"],
    {cwd: fileURLToPath(new URL("../../../", import.meta.url)), input: readFileSync(snapshot),
      timeout: 15000, stdio: ["pipe", "ignore", "inherit"]});
    if (result.status !== 0) throw result.error || new Error("Фикстура не восстановлена");
    await use();
  }, {auto: true}],
  admin: async ({playwright, baseURL}, use) => {
    const context = await playwright.request.newContext({baseURL});
    try {
      await loginApi(context, "admin");
      await use(context);
    } finally {
      await context.dispose();
    }
  },
  browserErrors: [async ({page}, use) => {
    const errors = [];
    page.on("pageerror", (e) => errors.push(e.name));
    page.on("console", (e) => {
      if (e.type() === "error" && e.text().includes("Content Security Policy")) errors.push("CSP");
    });
    await use(errors);
    expect(errors).toEqual([]);
  }, {auto: true}]
});
export {expect};
