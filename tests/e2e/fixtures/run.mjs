import {spawn, spawnSync} from "node:child_process";
import {getRandomValues, randomBytes} from "node:crypto";
import {closeSync, copyFileSync, mkdirSync, mkdtempSync, openSync, writeFileSync} from "node:fs";
import net from "node:net";
import path from "node:path";
import {fileURLToPath} from "node:url";
import {setTimeout} from "node:timers/promises";

const projectRoot = fileURLToPath(new URL("../../../", import.meta.url));
const testsRoot = fileURLToPath(new URL("../", import.meta.url));
const target = path.join(projectRoot, "target");
const mode = process.argv[2] === "--postman" ? "postman" : "playwright";
const name = "stage09" + mode + randomBytes(5).toString("hex");
const env = {...process.env};
for (const key of ["SPRING_PROFILES_ACTIVE", "SPRING_FLYWAY_LOCATIONS", "DEMO_DB_PASSWORD",
  "DEMO_DB_USER", "DEMO_DB_NAME", "DEMO_DB_PORT", "BOOTSTRAP_ADMIN_ENABLED", "COMPOSE_PROJECT_NAME",
  "COMPOSE_PROFILES", "COMPOSE_FILE"]) delete env[key];

const randomSecret = () => Buffer.from(getRandomValues(new Uint8Array(24))).toString("hex");
function ephemeralPort() {
  return new Promise((resolve, reject) => {
    const socket = net.createServer();
    socket.on("error", reject);
    socket.listen(0, "127.0.0.1", () => {
      const port = socket.address().port;
      socket.close(() => resolve(port));
    });
  });
}
function run(command, args, options = {}) {
  const result = spawnSync(command, args, {cwd: projectRoot, env, encoding: "utf8",
    stdio: "inherit", timeout: 90000, ...options});
  if (result.status !== 0) throw result.error || new Error(command + " завершился с кодом " + result.status);
  return result.stdout;
}
const compose = (...args) => run("docker",
  ["compose", "-p", name, "--profile", "demo", ...args]);

env.DEMO_DB_PORT = String(await ephemeralPort());
env.E2E_SERVER_PORT = String(await ephemeralPort());
env.E2E_BASE_URL = "http://127.0.0.1:" + env.E2E_SERVER_PORT;
env.DEMO_DB_USER = "stage09";
env.DEMO_DB_NAME = "stage09";
env.DEMO_DB_PASSWORD = randomSecret();
env.BOOTSTRAP_ADMIN_ENABLED = "false";
for (const role of ["ADMIN", "STUDENT", "TEACHER", "PENDING"]) {
  env["DEMO_" + role + "_PASSWORD"] = randomSecret();
}
env.E2E_COMPOSE_PROJECT = name;
const runtime = mode === "postman" ? path.join(projectRoot, "tmp") : target;
mkdirSync(runtime, {recursive: true});
const dir = mkdtempSync(path.join(runtime, "stage09-" + mode + "-"));
const jar = path.join(dir, "school-schedule.jar");
copyFileSync(path.join(target, "school-schedule-0.1.0.jar"), jar);
env.E2E_SNAPSHOT = path.join(dir, "snapshot.sql");

let server;
let started = false;
let cleaning = false;
function cleanup() {
  if (cleaning) return;
  cleaning = true;
  if (server?.exitCode === null) server.kill();
  if (started) compose("down", "--volumes");
}
for (const [signal, status] of [["SIGINT", 130], ["SIGTERM", 143]]) {
  process.once(signal, () => {
    cleanup();
    process.exit(status);
  });
}

try {
  started = true;
  compose("up", "-d", "--wait", "postgres-demo");
  const start = async () => {
    const log = openSync(path.join(dir, "server.log"), "a", 0o600);
    try {
      server = spawn("java", ["-jar", jar,
        "--spring.profiles.active=demo", "--server.port=" + env.E2E_SERVER_PORT],
      {cwd: projectRoot, env, stdio: ["ignore", log, log]});
    } finally {
      closeSync(log);
    }
    for (let attempt = 0; attempt < 120; attempt++) {
      if (server.exitCode !== null) throw new Error("Сервер завершился до запуска");
      try {
        if ((await fetch(env.E2E_BASE_URL + "/api/health")).ok) return;
      } catch {
        // До готовности порт закрыт.
      }
      await setTimeout(250);
    }
    throw new Error("Сервер не ответил на запрос проверки готовности");
  };
  await start();
  if (mode === "playwright") {
    const signature = () => run("docker",
      ["compose", "-p", name, "--profile", "demo", "exec", "-T", "postgres-demo",
        "psql", "-v", "ON_ERROR_STOP=1", "-At", "-U", "stage09", "-d", "stage09",
        "-c", "SELECT count(*), md5(string_agg(lessons::text, ',' ORDER BY id)) FROM lessons"],
      {stdio: ["ignore", "pipe", "inherit"]}).trim();
    const before = signature();
    if (!before.startsWith("662|")) throw new Error("Не загружены 662 демонстрационных урока");
    const stopped = new Promise((resolve) => server.once("exit", resolve));
    server.kill();
    await stopped;
    await start();
    if (signature() !== before) throw new Error("Перезапуск изменил демонстрационные уроки");
    console.log("Повторный запуск JAR: состав всех 662 уроков совпал");
  }
  const keep = ["users", "students", "teachers", "school_classes", "subgroups",
    "subjects", "classrooms", "lessons", "lesson_slots"];
  if (mode === "postman") {
    const envPath = path.join(dir, "local.runtime.postman_environment.json");
    const keys = {baseUrl: env.E2E_BASE_URL};
    for (const role of ["admin", "student", "teacher", "pending"]) {
      keys[role + "Email"] = role + (role === "pending" ? "1" : "") + "@example.test";
      keys[role + "Password"] = env["DEMO_" + role.toUpperCase() + "_PASSWORD"];
    }
    keys.registrationPassword = randomSecret();
    keys.newPassword = randomSecret();
    writeFileSync(envPath, JSON.stringify({
      name: "JavaKR Stage 09 (временное окружение)",
      values: Object.entries(keys).map(([key, value]) => ({
        key, value, type: key.toLowerCase().includes("password") ? "secret" : "default", enabled: true
      })), _postman_variable_scope: "environment"
    }, null, 2), {mode: 0o600});
    console.log("Окружение Postman: " + envPath);
    console.log("После запуска коллекции остановите это окружение через Ctrl+C");
    await new Promise((resolve) => server.once("exit", resolve));
  } else {
    const dump = run("docker", ["compose", "-p", name, "--profile", "demo", "exec", "-T",
      "postgres-demo", "pg_dump", "--data-only", "--no-owner", "--no-acl",
      "--exclude-table=flyway_schema_history", "-U", "stage09", "-d", "stage09"],
    {stdio: ["ignore", "pipe", "inherit"], maxBuffer: 8 * 1024 * 1024});
    writeFileSync(env.E2E_SNAPSHOT,
      "BEGIN;\nTRUNCATE " + keep.join(", ") + " RESTART IDENTITY;\n" + dump + "\nCOMMIT;\n",
    {mode: 0o600});
    env.E2E_REPORT_DIR = dir;
    console.log("Отчёты Playwright: " + dir);
    run(process.execPath, ["node_modules/playwright/cli.js", "test", ...process.argv.slice(2)],
      {cwd: testsRoot, timeout: 360000});
  }
} finally {
  cleanup();
}
