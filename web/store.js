// Данные на телефоне (localStorage) и загрузка с сервера. Всё работает офлайн с последней копией.
import { merge, todayStr, mondayOf, addDays, isoWeek, DEFAULT_ROAD } from "./core.js";

export const API = "https://izyday-api.izyexam-site.workers.dev";
export const APK_URL = "https://github.com/medstep-qbank/izyday/releases/latest/download/izyday.apk";

const load = (k, d) => { try { return JSON.parse(localStorage.getItem("izy." + k)) ?? d; } catch { return d; } };
const save = (k, v) => localStorage.setItem("izy." + k, JSON.stringify(v));

export const state = {
  settings: load("settings", { groupId: null, groupTitle: "", road: DEFAULT_ROAD, lastSync: 0 }),
  meta: load("meta", null),
  weeks: load("weeks", {}),          // { "2026-W49": { monday, lessons, message, contentHash } } — только текущей группы
  overrides: load("overrides", {}),  // правки хранятся отдельно от данных сайта
  customs: load("customs", []),
  buildings: load("buildings", {}),  // свои адреса, время в пути, маршруты
};

export function persist(...keys) { for (const k of keys) save(k, state[k]); }

export function lessons() {
  const site = Object.values(state.weeks).flatMap((w) => w.lessons);
  const mondays = new Set(Object.values(state.weeks).map((w) => w.monday));
  const serverAddr = Object.fromEntries((state.meta?.buildings ?? []).map((b) => [b.name, b.address]));
  return merge(site, state.overrides, state.customs, mondays, state.settings.groupId).map((l) =>
    l.address || !l.building ? l : { ...l, address: state.buildings[l.building]?.address || serverAddr[l.building] || null });
}

/** Корпуса: своё поверх серверного адреса. */
export function buildingInfo(name) {
  const own = state.buildings[name] ?? {};
  const server = state.meta?.buildings?.find((b) => b.name === name)?.address;
  return { name, ...own, address: own.address || server || "" };
}

async function getJson(path, headers = {}) {
  const res = await fetch(API + path, { headers, cache: "no-store" });
  if (res.status === 304) return null;
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.message || `Ошибка сервера (${res.status})`);
  return data;
}

export async function loadMeta() {
  state.meta = await getJson("/v1/meta");
  persist("meta");
  return state.meta;
}

/** Текущая и следующая неделя; при ошибке старые данные остаются. Возвращает изменённые пары. */
export async function sync() {
  const g = state.settings.groupId;
  if (!g) return [];
  loadMeta().catch(() => {});
  const monday = mondayOf(todayStr());
  const changed = [];
  for (const m of [monday, addDays(monday, 7)]) {
    const week = isoWeek(m);
    const old = state.weeks[week];
    const dto = await getJson(`/v1/schedule?group=${encodeURIComponent(g)}&week=${week}`, old ? { "If-None-Match": `"${old.contentHash}"` } : {});
    if (!dto) continue;
    if (old) {
      const before = new Map(old.lessons.map((l) => [l.lessonKey, l.contentHash]));
      changed.push(...dto.lessons.filter((l) => before.get(l.lessonKey) !== l.contentHash));
    }
    state.weeks[week] = { monday: dto.monday, lessons: dto.lessons, message: dto.message, contentHash: dto.contentHash };
  }
  // храним месяц истории, не больше
  const oldest = addDays(monday, -28);
  for (const [k, w] of Object.entries(state.weeks)) if (w.monday < oldest) delete state.weeks[k];
  state.settings.lastSync = Date.now();
  persist("weeks", "settings");
  return changed;
}

/** Раз в день — анонимная отметка в счётчике пользователей (только случайный номер установки). */
export async function pingDaily() {
  const day = todayStr();
  if (localStorage.getItem("izy.lastPing") === day) return;
  let id = localStorage.getItem("izy.installId");
  if (!id) { id = crypto.randomUUID(); localStorage.setItem("izy.installId", id); }
  const res = await fetch(API + "/v1/ping", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ id, platform: "web" }) });
  if (res.ok) localStorage.setItem("izy.lastPing", day);
}

export function chooseGroup(id, title) {
  if (id !== state.settings.groupId) state.weeks = {}; // чужие недели не смешиваем; правки привязаны к группе и остаются
  Object.assign(state.settings, { groupId: id, groupTitle: title, lastSync: 0 });
  persist("settings", "weeks");
}
