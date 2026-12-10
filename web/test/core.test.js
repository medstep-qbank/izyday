// Те же сценарии, что в Android-тестах: правки, дорога, время по Бишкеку.
import { test } from "node:test";
import assert from "node:assert/strict";
import { usersLabel, merge, keepMine, nowAndNext, leaveFor, transferKey, isoWeek, mondayOf, todayStr, instantOf, DEFAULT_ROAD } from "../core.js";

const W49 = new Set(["2026-11-30"]);
const lesson = (key, { date = "2026-12-01", start = "08:00", end = "09:30", room = "ауд. 523", building = "Корпус 4" } = {}) => ({
  lessonKey: key, groupId: "1", date, startTime: start, endTime: end, subject: "Химия " + key, lessonType: "Практика",
  building, room, contentHash: `h-${key}-${room}`,
});
const edit = (base, ch = {}) => ({ lessonKey: base.lessonKey, baseHash: base.contentHash, base, cancelled: false, createdAt: 1, updatedAt: 1, ...ch });
const ov = (...list) => Object.fromEntries(list.map((o) => [o.lessonKey, o]));

test("без правок — как на сайте, по времени", () => {
  const r = merge([lesson("b", { start: "10:10" }), lesson("a")], {}, [], W49, "1");
  assert.deepEqual(r.map((x) => x.id), ["a", "b"]);
  assert.ok(r.every((x) => x.origin === "site"));
});

test("правка, конфликт, оставить мою, принять сайт", () => {
  const old = lesson("a"), updated = lesson("a", { room: "ауд. 999" });
  const o = edit(old, { room: "ауд. 305" });
  assert.equal(merge([old], ov(o), [], W49, "1")[0].origin, "edited");
  const c = merge([updated], ov(o), [], W49, "1")[0];
  assert.equal(c.origin, "conflict");
  assert.equal(c.room, "ауд. 305");
  assert.equal(c.site.room, "ауд. 999");
  assert.equal(merge([updated], ov(keepMine(o, updated)), [], W49, "1")[0].origin, "edited");
  assert.equal(merge([updated], {}, [], W49, "1")[0].room, "ауд. 999");
});

test("пропала с сайта — перенесённая мной; неделя не загружена — обычная правка", () => {
  assert.equal(merge([], ov(edit(lesson("a"), { date: "2026-12-03" })), [], W49, "1")[0].origin, "orphan");
  const old = lesson("a", { date: "2026-11-24" });
  assert.equal(merge([], ov(edit(old, { date: "2026-12-01" })), [], W49, "1")[0].origin, "edited");
});

test("перенос на другой день, отмена, своя пара, чужая группа", () => {
  const l = lesson("a");
  const moved = merge([l], ov(edit(l, { date: "2026-12-04" })), [], W49, "1");
  assert.deepEqual(moved.map((x) => x.date), ["2026-12-04"]);
  assert.equal(merge([l], ov(edit(l, { cancelled: true })), [], W49, "1")[0].cancelled, true);
  const c = { id: 7, date: "2026-12-01", startTime: "09:00", endTime: "10:00", subject: "Отработка" };
  assert.deepEqual(merge([lesson("a"), lesson("b", { start: "10:10" })], {}, [c], W49, "1").map((x) => x.id), ["a", "custom:7", "b"]);
  assert.equal(merge([], ov(edit(l, { date: "2026-12-03" })), [], W49, "2").length, 0, "правки другой группы не видны");
});

const B = { "Корпус 4": { travelFromHomeMin: 25, routes: "№7, №265" }, "СУНКБ": { travelFromHomeMin: 40 } };
const S = (id, start, end, building, cancelled = false) => ({ id, date: "2026-12-01", startTime: start, endTime: end, building, cancelled });
const at = (t) => instantOf("2026-12-01", t);

test("выйти в: от дома, переезд, пара корпусов, тот же корпус, короткий перерыв, не настроено", () => {
  const a = S("a", "08:00", "09:30", "Корпус 4"), c = S("c", "11:00", "12:30", "СУНКБ");
  assert.equal(leaveFor(a, [a], B).at, at("07:25"));
  assert.equal(leaveFor(a, [a], B).routes, "№7, №265");
  assert.equal(leaveFor(c, [a, c], B).at, at("10:35"));
  assert.equal(leaveFor(c, [a, c], B, { ...DEFAULT_ROAD, pairTransfers: { [transferKey("СУНКБ", "Корпус 4")]: 30 } }).at, at("10:20"));
  assert.equal(leaveFor(S("x", "10:10", "11:45", "Корпус 4"), [a, S("x", "10:10", "11:45", "Корпус 4")], B), null);
  const short = S("s", "09:45", "11:00", "СУНКБ");
  assert.equal(leaveFor(short, [a, short], B).at, at("09:30"));
  assert.equal(leaveFor(S("g", "08:00", "09:30", "Гл. корпус"), [], B), null);
  assert.equal(leaveFor(c, [S("a", "08:00", "09:30", "Корпус 4", true), c], B).fromHome, true);
});

test("сейчас и следующая, отменённые пропускаются", () => {
  const a = S("a", "08:00", "09:30", "К"), x = S("x", "09:40", "09:50", "К", true), c = S("c", "10:10", "11:45", "К");
  const r = nowAndNext([a, x, c], at("09:00"));
  assert.equal(r.current.id, "a");
  assert.equal(r.next.id, "c");
});

test("время по Бишкеку и недели", () => {
  assert.equal(todayStr(Date.UTC(2026, 10, 29, 18, 30)), "2026-11-30"); // Вс 18:30 UTC = Пн 00:30 Бишкек
  assert.equal(todayStr(Date.UTC(2026, 10, 29, 17, 59)), "2026-11-29");
  assert.equal(mondayOf("2026-12-04"), "2026-11-30");
  assert.equal(isoWeek("2026-11-30"), "2026-W49");
  assert.equal(isoWeek("2026-12-28"), "2026-W53");
  assert.equal(isoWeek("2027-01-04"), "2027-W01");
  assert.equal(at("08:00"), Date.parse("2026-12-01T02:00:00Z"));
});

test("надпись о пользователях: честное число, округление вниз, скрыта до 30", () => {
  assert.equal(usersLabel(undefined), null);
  assert.equal(usersLabel(29), null);
  assert.equal(usersLabel(37), 30);
  assert.equal(usersLabel(149), 100);
  assert.equal(usersLabel(1234), 1200);
});
