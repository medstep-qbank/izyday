// Всё время — строго Asia/Bishkek (UTC+6, без летнего времени).
export const BISHKEK_OFFSET_MS = 6 * 3600_000;
const DAY = 86400_000;

const ymd = (d: Date) => d.toISOString().slice(0, 10);

/** Понедельник недели (YYYY-MM-DD) для момента `ms` по Бишкеку. */
export function mondayOf(ms: number): string {
  const local = new Date(ms + BISHKEK_OFFSET_MS);
  const dow = (local.getUTCDay() + 6) % 7; // Пн = 0
  return ymd(new Date(local.getTime() - dow * DAY));
}

/** ISO-неделя «2026-W49» по дате понедельника. */
export function isoWeek(monday: string): string {
  const d = new Date(monday + "T00:00:00Z");
  const thursday = new Date(d.getTime() + 3 * DAY); // год недели = год её четверга
  const year = thursday.getUTCFullYear();
  const jan1 = Date.UTC(year, 0, 1);
  const week = Math.floor((thursday.getTime() - jan1) / DAY / 7) + 1;
  return `${year}-W${String(week).padStart(2, "0")}`;
}

/** Дата понедельника по «2026-W49», или null если формат неверный. */
export function weekToMonday(week: string): string | null {
  const m = /^(\d{4})-W(\d{2})$/.exec(week);
  if (!m) return null;
  const year = +m[1], w = +m[2];
  if (w < 1 || w > 53) return null;
  const jan4 = new Date(Date.UTC(year, 0, 4)); // 4 января всегда в 1-й неделе
  const week1Monday = jan4.getTime() - ((jan4.getUTCDay() + 6) % 7) * DAY;
  const monday = ymd(new Date(week1Monday + (w - 1) * 7 * DAY));
  return isoWeek(monday) === week ? monday : null; // отсекает W53 в годах без неё
}

export function addDays(date: string, days: number): string {
  return ymd(new Date(Date.parse(date + "T00:00:00Z") + days * DAY));
}
