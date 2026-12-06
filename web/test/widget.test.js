// Прогон виджета Scriptable в Node: имитация API Scriptable, все состояния и размеры.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { bishkek, todayStr, mondayOf, addDays } from "../core.js";

const core = readFileSync(new URL("../core.js", import.meta.url), "utf8").replace(/^export /gm, "");
const tpl = readFileSync(new URL("../widget.js", import.meta.url), "utf8");

/** Запускает виджет; возвращает все тексты и данные виджета. */
async function run(family, lessons, { offline = false } = {}) {
  const texts = [];
  class Stack {
    addText(s) { texts.push(s); return {}; }
    addStack() { return new Stack(); }
    addDate(d) { texts.push("⏱" + d.toISOString()); return { applyTimerStyle() {} }; }
    addImage() { return {}; }
    addSpacer() {} centerAlignContent() {} bottomAlignContent() {} layoutVertically() {} setPadding() {}
  }
  class ListWidget extends Stack { async presentMedium() {} }
  class DrawContext { addPath() {} setFillColor() {} fillPath() {} getImage() { return {}; } }
  const monday = mondayOf(todayStr());
  const env = {
    ListWidget, DrawContext, LinearGradient: class {}, Point: class {}, Size: class {}, Rect: class {},
    Path: class { addRoundedRect() {} },
    Color: Object.assign(class {}, { white: () => ({}) }),
    Font: new Proxy({}, { get: () => () => ({}) }),
    SFSymbol: { named: () => ({ applyFont() {}, image: {} }) },
    Request: class {
      constructor(u) { this.u = u; }
      async loadJSON() {
        if (offline) throw new Error("нет сети");
        const week = this.u.match(/week=([\d-W]+)/)[1];
        return { monday: week.endsWith(isoWeekOf(monday)) ? monday : addDays(monday, 7), lessons: week.endsWith(isoWeekOf(monday)) ? lessons : [] };
      }
    },
    FileManager: { local: () => ({ joinPath: (a, b) => a + "/" + b, cacheDirectory: () => "/tmp", writeString() {}, fileExists: () => false }) },
    config: { runsInWidget: true, widgetFamily: family },
    Script: { setWidget(w) { env.result = w; }, complete() {} },
  };
  const cfg = { api: "x", site: "https://izyday", groupId: "1", groupTitle: "гр. 1", road: { mode: "bus", marginMin: 10, transferMin: 15, pairTransfers: {} },
    buildings: { "Корпус 4": { travelFromHomeMin: 30, routes: "№7" } }, overrides: {}, customs: [] };
  const src = tpl.replace("/*CONFIG*/", `const CONFIG = ${JSON.stringify(cfg)};`).replace("/*CORE*/", core);
  const AsyncFn = Object.getPrototypeOf(async function () {}).constructor;
  await new AsyncFn(...Object.keys(env), src)(...Object.values(env));
  return { texts, widget: env.result };
}
const isoWeekOf = (m) => { const t = new Date(Date.parse(m + "T00:00:00Z") + 3 * 864e5); const y = t.getUTCFullYear(); return String(Math.floor((t - Date.UTC(y, 0, 1)) / 864e5 / 7) + 1).padStart(2, "0"); };

// пары сегодня относительно текущего времени (по Бишкеку)
const at = (minFromNow) => bishkek(Date.now() + minFromNow * 60e3);
const lesson = (key, fromMin, toMin, building = "Корпус 4") => {
  const s = at(fromMin), e = at(toMin);
  return { lessonKey: key, groupId: "1", date: s.date, startTime: s.time, endTime: e.time, subject: "Предмет " + key, lessonType: "Практика", building, room: "ауд. 1", contentHash: key };
};
const FAMILIES = ["small", "medium", "large", "accessoryRectangular"];

test("идёт пара: «сейчас», отсчёт до конца, дальше — следующая", async (t) => {
  if (at(-30).date !== at(130).date) return t.skip("около полуночи");
  for (const f of FAMILIES) {
    const { texts, widget } = await run(f, [lesson("a", -30, 60), lesson("b", 70, 130)]);
    assert.ok(texts.some((s) => /Сейчас/i.test(s)), f + ": " + texts.join(" | "));
    assert.ok(texts.includes("Предмет a"), f);
    assert.ok(widget.refreshAfterDate > new Date(), f + ": перерисовка в будущем");
  }
});

test("следующая пара: «выйти в» и отсчёт", async (t) => {
  if (at(0).date !== at(80).date) return t.skip("около полуночи");
  for (const f of ["small", "medium", "large"]) {
    const { texts } = await run(f, [lesson("b", 60, 80)]); // дорога 30 + запас 10 → выйти через 20 мин
    assert.ok(texts.some((s) => /Следующая/i.test(s)), f + ": " + texts.join(" | "));
    assert.ok(texts.some((s) => s.startsWith("Выйти в ")), f + ": " + texts.join(" | "));
  }
});

test("пар больше нет и нет данных без интернета", async () => {
  const free = await run("medium", [lesson("p", -120, -60)]);
  assert.ok(free.texts.some((s) => /больше нет|пар нет/.test(s)), free.texts.join(" | "));
  const off = await run("medium", [], { offline: true });
  assert.ok(off.texts.includes("Нет данных"), off.texts.join(" | "));
});
