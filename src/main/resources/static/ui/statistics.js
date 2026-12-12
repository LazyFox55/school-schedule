import {button, feedback, message, node, pageHeader, ROLE_LABEL, showError, table} from "./components.js";
import {request} from "./http.js";

const integer = new Intl.NumberFormat("ru-RU");
const percent = new Intl.NumberFormat("ru-RU", {minimumFractionDigits: 2, maximumFractionDigits: 2});
const number = (value) => integer.format(value);
const percentage = (value) => value === null ? "Нет данных" : percent.format(value) + " %";

function accessibleTable(headers, rows) {
  return node("details", {class: "statistics-table"},
    node("summary", {}, "Табличное представление"), table(headers, rows));
}

function panel(id, title, labels, height = null) {
  const section = node("section", {class: "statistics-panel", "aria-labelledby": id + "-title"},
    node("h2", {id: id + "-title"}, title));
  if (!labels.length) {
    section.append(node("p", {class: "feedback"}, "Нет данных"));
    return {section, canvas: null};
  }
  const canvas = node("canvas", {id, role: "img", "aria-label": title}, title);
  const area = node("div", {class: "chart-area"}, canvas);
  if (height !== null) area.style.height = height + "px";
  section.append(area);
  return {section, canvas};
}

export async function showStatistics({workspace, signal}) {
  const loading = feedback();
  const error = feedback("alert");
  error.classList.add("feedback--error");
  workspace.replaceChildren(pageHeader("Статистика",
    node("p", {}, "Показатели повторяющейся учебной недели")), loading, error);
  const content = node("div", {class: "statistics-content"});
  workspace.append(content);
  let charts = [];
  let data;
  let panels;

  function destroy() {
    charts.forEach((chart) => chart.destroy());
    charts = [];
  }
  signal.addEventListener("abort", destroy, {once: true});
  window.addEventListener("theme-change", drawCharts, {signal});

  function bars(canvas, labels, values, total, format, color, theme) {
    if (!canvas) return;
    charts.push(new window.Chart(canvas, {
      type: "bar",
      data: {labels, datasets: [{data: values, backgroundColor: color, borderRadius: 4}]},
      options: {
        indexAxis: "y", responsive: true, maintainAspectRatio: false, animation: false,
        color: theme.text,
        layout: {padding: {right: 10}},
        scales: {
          x: {
            min: 0, suggestedMax: total, max: total === 100 ? 100 : undefined,
            grid: {color: theme.border}, ticks: {color: theme.muted, precision: 0,
              callback: (v) => total === 100 ? v + " %" : number(v)}
          },
          y: {grid: {display: false}, ticks: {color: theme.text, autoSkip: false,
            callback(value) {
              const label = this.getLabelForValue(value);
              const limit = canvas.clientWidth < 430 ? 23 : 34;
              return label.length > limit ? label.slice(0, limit - 1) + "…" : label;
            }}}
        },
        plugins: {legend: {display: false}, tooltip: {callbacks: {
          title: (items) => labels[items[0].dataIndex],
          label: (context) => format(context.raw)
        }}}
      }
    }));
  }

  function drawCharts() {
    if (signal.aborted || !data || !panels) return;
    destroy();
    const style = getComputedStyle(document.documentElement);
    const color = (name) => style.getPropertyValue(name).trim();
    const theme = {text: color("--text"), border: color("--border"), muted: color("--text-secondary")};
    if (panels.roles.canvas) {
      charts.push(new window.Chart(panels.roles.canvas, {
        type: "doughnut",
        data: {labels: panels.roleLabels, datasets: [{data: panels.roleValues,
          backgroundColor: [...["--math-accent", "--english-accent", "--history-accent"].map(color),
            document.documentElement.dataset.theme === "dark" ? "#8d8995" : "#94919a"],
          borderColor: color("--surface"), borderWidth: 3}]},
        options: {responsive: true, maintainAspectRatio: false, animation: false, cutout: "66%",
          plugins: {legend: {display: false}, tooltip: {callbacks: {
            label: (point) => point.label + " · " + number(point.raw)
          }}}}
      }));
    }
    bars(panels.teachers.canvas, data.teacherLoad.map((item) => item.teacherName),
      data.teacherLoad.map((item) => item.lessonsPerWeek), 1,
      (v) => number(v) + " уроков за неделю", color("--math-accent"), theme);
    bars(panels.rooms.canvas, data.classroomUsage.map((item) => item.classroomCode),
      data.classroomUsage.map((item) => item.usagePercent), 100,
      percentage, color("--english-accent"), theme);
  }

  function drawContent() {
    const {overview, teacherLoad, classroomUsage} = data;
    const metric = (label, value) => node("div", {class: "stat-metric"},
      node("strong", {}, number(value)), node("span", {}, label));
    const metrics = node("section", {class: "statistics-panel", "aria-labelledby": "overview-title"},
      node("h2", {id: "overview-title"}, "Пользователи и основные объекты"),
      node("div", {class: "stat-metrics"}, metric("Пользователи", overview.usersTotal),
        metric("Классы", overview.classes), metric("Учителя", overview.teachers),
        metric("Предметы", overview.subjects), metric("Кабинеты", overview.classrooms)));
    const roleLabels = Object.keys(ROLE_LABEL).map((role) => ROLE_LABEL[role]);
    const roleValues = Object.keys(ROLE_LABEL).map((role) => overview.usersByRole[role]);
    const roles = panel("role-chart", "Пользователи по ролям", overview.usersTotal
      ? [...roleLabels, "Без назначенной роли"] : []);
    const roleColors = ["math", "english", "history"];
    roles.section.append(node("ul", {class: "role-legend"}, roleLabels.map((label, index) =>
      node("li", {}, node("span", {class: "role-marker role-marker--" + roleColors[index],
        "aria-hidden": "true"}), label, node("strong", {}, number(roleValues[index]))))));
    roles.section.append(node("p", {class: "role-unassigned"}, node("span", {class: "role-marker role-marker--unassigned", "aria-hidden": "true"}),
      "Без назначенной роли: ", node("strong", {}, number(overview.usersWithoutRole))));
    const teachers = panel("teacher-chart", "Недельная нагрузка преподавателей", teacherLoad,
      Math.max(168, teacherLoad.length * 22 + 48));
    if (teacherLoad.length) teachers.section.append(accessibleTable(["Преподаватель", "Уроки за неделю"],
      teacherLoad.map((item) => [item.teacherName, number(item.lessonsPerWeek)])));
    const rooms = panel("classroom-chart", "Загруженность кабинетов", classroomUsage,
      Math.max(168, classroomUsage.length * 22 + 48));
    if (classroomUsage.length) rooms.section.append(accessibleTable(
      ["Кабинет", "Занятые слоты", "Доступные слоты", "Загруженность"],
      classroomUsage.map((item) => [item.classroomCode, number(item.occupiedSlots),
        number(item.totalSlots), percentage(item.usagePercent)])));
    panels = {roles, roleLabels: [...roleLabels, "Без назначенной роли"],
      roleValues: [...roleValues, overview.usersWithoutRole], teachers, rooms};
    content.replaceChildren(node("div", {class: "statistics-grid statistics-grid--summary"},
      metrics, roles.section), node("div", {class: "statistics-grid"}, teachers.section, rooms.section));
    drawCharts();
  }

  async function load() {
    message(error, "");
    message(loading, "Загрузка статистики…");
    try {
      [data] = await Promise.all([
        request("/api/statistics", {signal}), import("./vendor/chart-4.6.3.umd.min.js")
      ]);
      if (signal.aborted) return;
      drawContent();
    } catch (failure) {
      if (!signal.aborted) {
        destroy();
        content.replaceChildren();
        showError(error, failure);
        error.append(button("Повторить загрузку", load));
      }
    } finally {
      if (!signal.aborted) message(loading, "");
    }
  }

  await load();
}
