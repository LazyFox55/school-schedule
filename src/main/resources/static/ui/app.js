import {showAccounts} from "./accounts.js";
import {button, closeModal, feedback, icon, message, node, ROLE_LABEL, showError} from "./components.js";
import {showDirectory} from "./directories.js";
import {request} from "./http.js";
import {showProfile} from "./profile.js";
import {showSchedule} from "./schedule.js";
import {showStatistics} from "./statistics.js";
import {setupTheme} from "./theme.js";

const workspace = document.querySelector("#workspace");
const navigation = document.querySelector("#navigation");
const profileLink = document.querySelector("#profile-link");
const panel = document.querySelector("#day-panel");
const author = document.querySelector("#about-content");
const layout = document.querySelector("#app-layout");
const profileRole = document.querySelector("#profile-role");
const profileAvatar = document.querySelector("#profile-avatar");
const directories = [
  ["students", "Ученики", "person"], ["teachers", "Учителя", "person"],
  ["classes", "Классы", "calendar"], ["subjects", "Предметы", "book"],
  ["classrooms", "Кабинеты", "door"], ["accounts", "Аккаунты", "person"]
];
const schedulePages = new Set(["schedule", "classes-schedule", "classroom"]);
const preferences = {};
let activeRoute;
let leaving = false;

setupTheme(document.querySelector("#theme-switch"), document.querySelector("#theme-label"));
window.addEventListener("hashchange", () => draw(true));
window.addEventListener("session-expired", () => exit("expired"));
window.addEventListener("pagehide", clear);
window.addEventListener("pageshow", (event) => {
  if (event.persisted) {
    leaving = false;
    draw();
  }
});

function clear() {
  activeRoute?.abort();
  closeModal();
  workspace.replaceChildren();
  navigation.replaceChildren();
  profileRole.textContent = "";
  profileAvatar.textContent = "";
  clearCalendar();
  for (const key of Object.keys(preferences)) delete preferences[key];
}

function clearCalendar() {
  if (!panel) return;
  panel.hidden = true;
  for (const id of ["daily-lessons", "calendar-dates", "selected-date", "calendar-month"]) {
    document.querySelector("#" + id).replaceChildren();
  }
  for (const id of ["previous-month", "next-month", "previous-day", "next-day"]) {
    document.querySelector("#" + id).onclick = null;
  }
}

function exit(reason) {
  if (leaving) return;
  leaving = true;
  clear();
  location.replace("/login.html?notice=" + reason);
}

function links(role) {
  const options = [["schedule", "Расписание", "calendar"]];
  if (role === "TEACHER") options.push(["classes-schedule", "Расписание классов", "calendar"]);
  if (role !== "STUDENT") options.push(["classroom", "Занятость кабинетов", "door"]);
  if (role === "ADMIN") options.push(...directories, ["stats", "Статистика", "book"]);
  options.push(["author", "Об авторе", "info"]);
  return options;
}

function renderMenu(profile, route, options) {
  navigation.replaceChildren(...options.map(([id, title, symbol]) => {
    const current = route === id;
    const className = "nav-item" + (current ? " nav-item--active" : "");
    const href = id === "author" ? "/about.html" : (author ? "/signed-in.html" : "") + "#" + id;
    return node("a", {class: className, href, "aria-current": current ? "page" : null},
      icon(symbol), title);
  }));
  profileLink.removeAttribute("aria-current");
  if (route === "profile") profileLink.setAttribute("aria-current", "page");
  profileRole.textContent = ROLE_LABEL[profile.role];
  profileAvatar.textContent = (profile.student?.fullName || profile.teacher?.fullName ||
    ROLE_LABEL[profile.role]).charAt(0).toUpperCase();
}

async function draw(focus = false) {
  if (leaving) return;
  activeRoute?.abort();
  closeModal();
  const controller = new AbortController();
  activeRoute = controller;
  const {signal} = controller;
  const loading = feedback();
  message(loading, "Загрузка…");
  workspace.replaceChildren(loading);
  clearCalendar();
  layout.classList.add("layout--wide");
  try {
    const profile = await request("/api/profile", {signal});
    if (signal.aborted) return;
    const options = links(profile.role);
    const requested = author ? "author" : location.hash.slice(1) || "schedule";
    const route = requested === "profile" || options.some(([id]) =>
      id === requested && (id !== "author" || Boolean(author))) ? requested : "schedule";
    if (route !== requested) history.replaceState(null, "", "/signed-in.html#schedule");
    renderMenu(profile, route, options);
    const context = {workspace, profile, signal, preferences, exit};
    if (route === "author") {
      workspace.replaceChildren(author.content.cloneNode(true));
    } else if (schedulePages.has(route)) {
      layout.classList.remove("layout--wide");
      await showSchedule(context, route);
    } else if (route === "accounts") {
      await showAccounts(context);
    } else if (route === "stats") {
      await showStatistics(context);
    } else if (route === "profile") {
      showProfile(context);
    } else {
      await showDirectory(context, route);
    }
    if (focus && !signal.aborted) workspace.querySelector("h1")?.focus();
  } catch (error) {
    if (signal.aborted || leaving) return;
    const box = feedback("alert");
    box.classList.add("feedback--error");
    showError(box, error);
    box.append(button("Повторить загрузку", () => draw(focus)));
    workspace.replaceChildren(box);
  }
}

draw();
