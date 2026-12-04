import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync, readdirSync } from "node:fs";
import { parseGroups, parseSchedule, splitPlace } from "../src/parser.ts";

const fx = (name: string) => readFileSync(new URL("./fixtures/" + name, import.meta.url), "utf8");

test("список групп: 22 факультета, 974 группы, id строками", () => {
  const f = parseGroups(fx("groups.json"));
  assert.equal(f.length, 22);
  const total = f.reduce((s, x) => s + x.courses.reduce((t, c) => t + c.groups.length, 0), 0);
  assert.equal(total, 974);
  const lech1 = f.find((x) => x.id === "0")!;
  assert.equal(lech1.name, "Лечебное дело №1");
  const g14 = lech1.courses.find((c) => c.course === 1)!.groups.find((g) => g.name === "14")!;
  assert.equal(g14.id, "794");
  assert.ok(f.some((x) => x.id === "110д"), "нечисловой id факультета сохраняется");
});

test("расписание Леч №1, 1 курс: пары, время, поток, суббота", async () => {
  const r = await parseSchedule(fx("schedule-lech1-k1-g1.json"), "1");
  assert.equal(r.kind, "ok");
  if (r.kind !== "ok") return;
  const first = r.lessons[0];
  assert.deepEqual(
    { date: first.date, startTime: first.startTime, endTime: first.endTime, subject: first.subject, lessonType: first.lessonType, building: first.building, room: first.room },
    { date: "2026-11-30", startTime: "08:00", endTime: "09:30", subject: "Иностранный язык", lessonType: "Практика", building: "Корпус 4", room: "Учебная ауд.-523 (ин.яз.)" },
  );
  const stom = await parseSchedule(fx("schedule-stom-k3-g1.json"), "498");
  assert.ok(stom.kind === "ok" && stom.lessons.some((l) => l.date === "2026-12-05"), "суббота у стоматологов");
  const lecture = r.lessons.find((l) => l.date === "2026-12-01" && l.lessonType === "Лекция")!;
  assert.deepEqual(lecture.stream, ["1", "2"]);
  assert.equal(lecture.building, "Кафедра (к.)", "место без запятых целиком идёт в корпус");
  assert.equal(lecture.room, undefined);
});

test("4 курс: пары по 135 мин и тема модуля", async () => {
  const r = await parseSchedule(fx("schedule-lech1-k4-g1.json"), "53");
  assert.equal(r.kind, "ok");
  if (r.kind !== "ok") return;
  const l = r.lessons.find((x) => x.date === "2026-12-03")!;
  assert.equal(l.startTime, "07:00");
  assert.equal(l.endTime, "09:15");
  assert.match(l.topic!, /Модуль/);
});

test("пустая неделя (каникулы)", async () => {
  const r = await parseSchedule(fx("schedule-lech1-k1-g1-holiday.json"), "1");
  assert.deepEqual(r, { kind: "empty", message: "На эту неделю занятия не поставлены" });
});

test("все fixtures: ключи пар уникальны и стабильны между прогонами", async () => {
  for (const f of readdirSync(new URL("./fixtures/", import.meta.url)).filter((n) => n.startsWith("schedule-"))) {
    const a = await parseSchedule(fx(f), "g");
    const b = await parseSchedule(fx(f), "g");
    assert.deepEqual(a, b);
    if (a.kind === "ok") {
      const keys = a.lessons.map((l) => l.lessonKey);
      assert.equal(new Set(keys).size, keys.length, f);
      for (const l of a.lessons) assert.match(l.startTime, /^\d{2}:\d{2}$/);
    }
  }
});

test("изменение аудитории меняет contentHash, но не lessonKey", async () => {
  const src = fx("schedule-lech1-k1-g1.json");
  const a = await parseSchedule(src, "1");
  const b = await parseSchedule(src.replace("Учебная ауд.-523", "Учебная ауд.-999"), "1");
  if (a.kind !== "ok" || b.kind !== "ok") assert.fail();
  assert.equal(a.lessons[0].lessonKey, b.lessons[0].lessonKey);
  assert.notEqual(a.lessons[0].contentHash, b.lessons[0].contentHash);
});

test("непонятный ответ — исключение (старые данные не затираем)", async () => {
  await assert.rejects(parseSchedule("<html>502</html>", "1"));
  await assert.rejects(parseSchedule('{"error":{"msg":"fail"}}', "1"));
  await assert.rejects(parseSchedule('{"1":{"d":"2026-11-30","l":{"1":{"d":"X","tm":"утром"}}}}', "1"));
});

test("разбор места", () => {
  assert.deepEqual(splitPlace("СУНКБ,корп.-5,1эт.,Лекц.зал-1"), { building: "СУНКБ", room: "Лекц.зал-1" });
  assert.deepEqual(splitPlace("Кафедра: Факультетской терапии"), { building: "Кафедра: Факультетской терапии" });
  assert.deepEqual(splitPlace('Зал блока "В" (морф.к.)'), { room: 'Зал блока "В" (морф.к.)' });
  assert.deepEqual(splitPlace(""), {});
});
