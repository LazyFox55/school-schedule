import path from "node:path";
import {defineConfig} from "@playwright/test";

const report = process.env.E2E_REPORT_DIR;
export default defineConfig({
  testDir: "./specs",
  fullyParallel: false,
  workers: 1,
  retries: 0,
  forbidOnly: true,
  timeout: 30000,
  expect: {timeout: 7000},
  outputDir: report ? path.join(report, "failures") : "../../target/stage09-e2e-failures",
  reporter: [
    ["list"],
    ["html", {outputFolder: report && path.join(report, "html"), open: "never"}],
    ["json", {outputFile: report && path.join(report, "playwright.json")}]
  ],
  use: {
    baseURL: process.env.E2E_BASE_URL,
    browserName: "chromium",
    channel: process.env.E2E_BROWSER_CHANNEL || "chrome",
    viewport: {width: 1440, height: 1000},
    timezoneId: "Europe/Moscow",
    locale: "ru-RU",
    screenshot: "only-on-failure",
    trace: "retain-on-failure"
  }
});
