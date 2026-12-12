import {button, feedback, fillOptions, message, node} from "./components.js";
import {endpoint, request} from "./http.js";

/** Загружает назначения для выбранного класса и сохраняет выбор в пределах открытой формы. */
export function subgroupField({classInput, input, unassigned, original, signal, onState}) {
  const box = feedback("status");
  const remembered = new Map();
  if (original?.classId) {
    remembered.set(String(original.classId), String(original.subgroupNumber ?? ""));
  }
  let pending;
  let loaded = false;
  const needsExplicitChoice = original?.subgroupNumber != null;

  function ready() {
    return loaded && input.value !== "unset";
  }

  async function load() {
    if (signal.aborted) return;
    pending?.abort();
    pending = new AbortController();
    const local = pending;
    const classId = classInput.value;
    loaded = false;
    input.disabled = true;
    message(box, "");
    onState();
    if (!classId) {
      fillOptions(input, [], unassigned);
      return;
    }
    message(box, "Загрузка подгрупп…");
    try {
      const result = await request(endpoint("/api/subgroups", {classId}), {signal: local.signal});
      if (local.signal.aborted || signal.aborted || classInput.value !== classId) return;
      const items = result.items.map(({number, label}) => [String(number), label]);
      let value = remembered.get(classId) ?? (needsExplicitChoice ? "unset" : "");
      if (value && !items.some(([id]) => id === value)) value = "unset";
      const available = [[ "", unassigned], ...items];
      if (value === "unset") available.unshift(["unset", "Выберите назначение"]);
      fillOptions(input, available, null, value);
      input.disabled = !items.length && value !== "unset";
      loaded = true;
      message(box, "");
      if (value === "unset") message(box, "Укажите подгруппу или выберите вариант без подгруппы");
      onState();
    } catch (failure) {
      if (local.signal.aborted || signal.aborted || classInput.value !== classId) return;
      box.hidden = false;
      box.replaceChildren(node("p", {}, "Не удалось загрузить подгруппы. " + failure.message),
        button("Повторить загрузку подгрупп", load));
      onState();
    }
  }

  input.addEventListener("change", () => {
    if (!loaded || signal.aborted) return;
    remembered.set(classInput.value, input.value);
    if (input.value !== "unset") message(box, "");
    onState();
  });
  classInput.addEventListener("change", load);
  signal.addEventListener("abort", () => pending?.abort(), {once: true});
  return {box, load, ready};
}
