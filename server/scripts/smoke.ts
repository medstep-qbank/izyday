// Проверка запущенного сервера по всем сценариям API.
// Запуск: node scripts/smoke.ts http://127.0.0.1:8787   (нужен .dev.vars с ADMIN_TOKEN)
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { isoWeek, mondayOf, addDays } from "../src/time.ts";

const base = process.argv[2] ?? "http://127.0.0.1:8787";
const adminToken = /ADMIN_TOKEN=(.+)/.exec(readFileSync(".dev.vars", "utf8"))![1].trim();

async function call(method: string, path: string, body?: unknown, headers: Record<string, string> = {}) {
  const res = await fetch(base + path, { method, headers: { "Content-Type": "application/json", ...headers }, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  return { status: res.status, etag: res.headers.get("ETag"), data: text ? JSON.parse(text) : null };
}
const admin = { Authorization: "Bearer " + adminToken };
const step = (s: string) => console.log("✔ " + s);

const meta = await call("GET", "/v1/meta");
assert.equal(meta.status, 200);
assert.equal(meta.data.faculties.length, 22);
assert.equal(meta.data.contactTelegram, "errrrmek");
assert.equal(meta.data.price, undefined, "приложение бесплатное");
step("meta: 22 факультета, без цены");

const week = isoWeek(mondayOf(Date.now()));
const s1 = await call("GET", `/v1/schedule?group=1&week=${week}`);
assert.equal(s1.status, 200, JSON.stringify(s1.data));
assert.ok(Array.isArray(s1.data.lessons));
step(`schedule: группа 1, ${week}, пар: ${s1.data.lessons.length}`);
assert.equal((await call("GET", `/v1/schedule?group=1&week=${week}`, undefined, { "If-None-Match": s1.etag! })).status, 304);
step("ETag: повторный запрос → 304");
assert.equal((await call("GET", `/v1/schedule?group=1&week=2026-49`)).status, 400);
assert.equal((await call("GET", `/v1/schedule?group=999999&week=${week}`)).status, 404);
assert.equal((await call("GET", `/v1/schedule?group=1&week=${isoWeek(addDays(mondayOf(Date.now()), 70))}`)).status, 404);
step("schedule: плохая неделя 400, чужая группа 404, далёкая неделя не качается");

assert.equal((await call("POST", "/v1/trial", { deviceId: "a".repeat(64) })).status, 404);
assert.equal((await call("PUT", "/v1/admin/settings", { announcement: "x" })).status, 401);
step("пробного периода больше нет; админка без пароля — 401");

const set = await call("PUT", "/v1/admin/settings", { announcement: "Тест", latestVersion: 2 }, admin);
assert.equal(set.data.latestVersion, 2);
assert.equal((await call("GET", "/v1/meta")).data.announcement, "Тест");
await call("PUT", "/v1/admin/settings", { announcement: "", latestVersion: 1 }, admin);
step("настройки: объявление и версия меняются без пересборки");

assert.equal((await call("PUT", "/v1/admin/buildings", [{ name: "Тестовый корпус", address: "ул. Тестовая, 1" }], admin)).status, 200);
assert.ok((await call("GET", "/v1/meta")).data.buildings.some((b: any) => b.name === "Тестовый корпус"));
step("адреса корпусов сохраняются и уходят в приложение");

const pingId = () => "t-" + crypto.randomUUID();
const ip = { "CF-Connecting-IP": "10.55.0." + Math.floor(Math.random() * 250) };
const before = (await call("GET", "/v1/meta")).data.users.month;
const id1 = pingId();
assert.equal((await call("POST", "/v1/ping", { id: id1, platform: "android" }, ip)).status, 200);
assert.equal((await call("POST", "/v1/ping", { id: id1, platform: "android" }, ip)).status, 200);
assert.equal((await call("GET", "/v1/meta")).data.users.month, before + 1, "повторная отметка той же установки не увеличивает число");
assert.equal((await call("POST", "/v1/ping", { id: "x", platform: "android" })).status, 400);
assert.equal((await call("POST", "/v1/ping", { id: pingId(), platform: "iphone-hack" })).status, 400);
for (let i = 0; i < 6; i++) await call("POST", "/v1/ping", { id: pingId(), platform: "web" }, ip);
assert.equal((await call("GET", "/v1/meta")).data.users.month, before + 5, "с одного адреса — не больше 5 новых установок в день");
step("счётчик: повтор не считается, мусор отклоняется, накрутка с одного адреса ограничена");

console.log("\nВсе сценарии прошли.");
