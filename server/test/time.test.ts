import { test } from "node:test";
import assert from "node:assert/strict";
import { mondayOf, isoWeek, weekToMonday } from "../src/time.ts";

test("понедельник считается по Бишкеку, а не по UTC", () => {
  // Вс 29.11 18:30 UTC = Пн 30.11 00:30 в Бишкеке
  assert.equal(mondayOf(Date.UTC(2026, 10, 29, 18, 30)), "2026-11-30");
  // Вс 29.11 17:59 UTC = Вс 29.11 23:59 в Бишкеке
  assert.equal(mondayOf(Date.UTC(2026, 10, 29, 17, 59)), "2026-11-23");
  assert.equal(mondayOf(Date.UTC(2026, 11, 4, 5, 0)), "2026-11-30");
});

test("ISO-недели туда и обратно, включая стык годов", () => {
  assert.equal(isoWeek("2026-11-30"), "2026-W49");
  assert.equal(weekToMonday("2026-W49"), "2026-11-30");
  assert.equal(isoWeek("2026-12-28"), "2026-W53");
  assert.equal(weekToMonday("2026-W53"), "2026-12-28");
  assert.equal(weekToMonday("2027-W01"), "2027-01-04");
  assert.equal(weekToMonday("2025-W53"), null, "в 2025 нет 53-й недели");
  assert.equal(weekToMonday("2026-49"), null);
});
