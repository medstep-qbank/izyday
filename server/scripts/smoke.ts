// Проверка запущенного сервера по всем сценариям API.
// Запуск: node scripts/smoke.ts http://127.0.0.1:8787   (нужны .dev.vars и .dev.pubkey)
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { generateCode, normalizeCode, hashCode, verifyToken } from "../src/license.ts";
import { isoWeek, mondayOf, addDays } from "../src/time.ts";

const base = process.argv[2] ?? "http://127.0.0.1:8787";
const adminToken = /ADMIN_TOKEN=(.+)/.exec(readFileSync(".dev.vars", "utf8"))![1].trim();
const pub = readFileSync(".dev.pubkey", "utf8").trim();
const rnd = () => [...crypto.getRandomValues(new Uint8Array(32))].map((b) => b.toString(16).padStart(2, "0")).join("");

async function call(method: string, path: string, body?: unknown, headers: Record<string, string> = {}) {
  const res = await fetch(base + path, { method, headers: { "Content-Type": "application/json", "CF-Connecting-IP": "10.9." + Math.floor(Math.random() * 250) + "." + Math.floor(Math.random() * 250), ...headers }, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  return { status: res.status, etag: res.headers.get("ETag"), data: text ? JSON.parse(text) : null };
}
const admin = { Authorization: "Bearer " + adminToken };
const step = (s: string) => console.log("✔ " + s);

const meta = await call("GET", "/v1/meta");
assert.equal(meta.status, 200);
assert.equal(meta.data.price, 500);
assert.equal(meta.data.contactTelegram, "errrrmek");
assert.equal(meta.data.faculties.length, 22);
step("meta: 22 факультета, цена 500, Telegram");

const week = isoWeek(mondayOf(Date.now()));
const s1 = await call("GET", `/v1/schedule?group=1&week=${week}`);
assert.equal(s1.status, 200, JSON.stringify(s1.data));
assert.ok(Array.isArray(s1.data.lessons));
step(`schedule: группа 1, ${week}, пар: ${s1.data.lessons.length} (загружено с сайта по требованию)`);
const s2 = await call("GET", `/v1/schedule?group=1&week=${week}`, undefined, { "If-None-Match": s1.etag! });
assert.equal(s2.status, 304);
step("ETag: повторный запрос → 304");
assert.equal((await call("GET", `/v1/schedule?group=1&week=2026-49`)).status, 400);
assert.equal((await call("GET", `/v1/schedule?group=999999&week=${week}`)).status, 404);
assert.equal((await call("GET", `/v1/schedule?group=1&week=${isoWeek(addDays(mondayOf(Date.now()), 70))}`)).status, 404);
step("schedule: плохая неделя 400, чужая группа 404, далёкая неделя не качается");

const devA = rnd(), devB = rnd();
const t1 = await call("POST", "/v1/trial", { deviceId: devA });
const trialPayload = await verifyToken(t1.data.token, pub, devA, Date.now());
assert.equal(trialPayload?.type, "trial");
const t2 = await call("POST", "/v1/trial", { deviceId: devA });
assert.equal((await verifyToken(t2.data.token, pub, devA, Date.now()))!.expiresAt, trialPayload!.expiresAt);
assert.equal((await call("POST", "/v1/trial", { deviceId: "abc" })).status, 400);
step("trial: токен подписан, повторный запрос не продлевает срок");

assert.equal((await call("GET", "/v1/admin/codes")).status, 401);
const code = generateCode();
const hash = await hashCode(normalizeCode(code)!);
assert.equal((await call("POST", "/v1/admin/codes", { hashes: [hash] }, admin)).status, 200);
step("admin: без токена 401, хэш кода загружен");

const a1 = await call("POST", "/v1/activate", { code: code.toLowerCase().replace(/-/g, " "), deviceId: devA });
assert.equal(a1.status, 200, JSON.stringify(a1.data));
const lic = (await verifyToken(a1.data.token, pub, devA, Date.now()))!;
assert.equal(lic.type, "license");
assert.ok(Math.abs(lic.expiresAt - Date.now() - 365 * 86400_000) < 60_000);
step("activate: код (в нижнем регистре, с пробелами) → лицензия на 365 дней");

const a2 = await call("POST", "/v1/activate", { code, deviceId: devA });
assert.equal((await verifyToken(a2.data.token, pub, devA, Date.now()))!.expiresAt, lic.expiresAt);
const tr = await call("POST", "/v1/trial", { deviceId: devA });
assert.equal((await verifyToken(tr.data.token, pub, devA, Date.now()))!.type, "license");
step("переустановка: тот же телефон получает лицензию заново, срок прежний");

const a3 = await call("POST", "/v1/activate", { code, deviceId: devB });
assert.equal(a3.status, 409);
assert.equal(a3.data.message, "Код уже использован на другом телефоне");
step("другой телефон: «Код уже использован»");

assert.equal((await call("POST", "/v1/admin/codes/reset", { hash }, admin)).status, 200);
const a4 = await call("POST", "/v1/activate", { code, deviceId: devB });
assert.equal(a4.status, 200);
assert.equal((await verifyToken(a4.data.token, pub, devB, Date.now()))!.expiresAt, lic.expiresAt);
assert.equal((await call("POST", "/v1/activate", { code, deviceId: devA })).status, 409);
step("смена телефона: после reset код работает на новом телефоне, срок НЕ продлён, старый отвязан");

assert.equal((await call("POST", "/v1/admin/codes/revoke", { hash }, admin)).status, 200);
assert.equal((await call("POST", "/v1/activate", { code, deviceId: devB })).status, 403);
step("revoke: отозванный код не активируется");

const devC = rnd();
const statuses = [];
for (let i = 0; i < 6; i++) statuses.push((await call("POST", "/v1/activate", { code: "AAAA-AAAA-AAAA", deviceId: devC }, { "CF-Connecting-IP": "10.0.0." + i })).status);
assert.deepEqual(statuses.slice(0, 5), [404, 404, 404, 404, 404]);
assert.equal(statuses[5], 429);
step("лимит: 6-я попытка за час → 429");

const set = await call("PUT", "/v1/admin/settings", { price: 450, announcement: "Тест" }, admin);
assert.equal(set.data.price, 450);
assert.equal((await call("GET", "/v1/meta")).data.announcement, "Тест");
await call("PUT", "/v1/admin/settings", { price: 500, announcement: "" }, admin);
step("настройки: цена и объявление меняются без пересборки");

console.log("\nВсе сценарии прошли.");
