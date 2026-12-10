// Логика расписания для веб-версии и виджета iPhone — та же, что в Android (core/*.kt).
// Без зависимостей и без DOM: этот файл целиком вставляется в скрипт виджета Scriptable.

// Бишкек: UTC+6 круглый год (летнего времени нет с 2005 года).
export const OFFSET = 6 * 3600e3;
export const DAY = 864e5;

export function bishkek(ms = Date.now()) {
  const iso = new Date(ms + OFFSET).toISOString();
  return { date: iso.slice(0, 10), time: iso.slice(11, 16) };
}
export const todayStr = (ms = Date.now()) => bishkek(ms).date;
export const addDays = (date, n) => new Date(Date.parse(date + "T00:00:00Z") + n * DAY).toISOString().slice(0, 10);
export const dow = (date) => (new Date(date + "T00:00:00Z").getUTCDay() + 6) % 7; // Пн = 0
export const mondayOf = (date) => addDays(date, -dow(date));
export const instantOf = (date, time) => Date.parse(`${date}T${time}:00+06:00`);

/** «2026-W49» по дате понедельника. */
export function isoWeek(monday) {
  const thursday = new Date(Date.parse(monday + "T00:00:00Z") + 3 * DAY);
  const year = thursday.getUTCFullYear();
  const week = Math.floor((thursday - Date.UTC(year, 0, 1)) / DAY / 7) + 1;
  return `${year}-W${String(week).padStart(2, "0")}`;
}

/**
 * Итоговое расписание = сайт + правки + свои пары.
 * origin: site | edited | conflict (сайт изменился после правки) | orphan (пары нет на сайте) | custom
 */
export function merge(site, overrides, customs, loadedMondays, groupId) {
  const byKey = new Map(site.map((l) => [l.lessonKey, l]));
  const own = Object.values(overrides).filter((o) => o.base.groupId === groupId);
  const ovByKey = new Map(own.map((o) => [o.lessonKey, o]));
  const out = [];
  for (const l of site) {
    const o = ovByKey.get(l.lessonKey);
    out.push(o ? apply(l, o, o.baseHash === l.contentHash ? "edited" : "conflict", l) : shown(l));
  }
  for (const o of own) {
    if (byKey.has(o.lessonKey)) continue;
    // пара «пропала с сайта», только если её неделя загружена; иначе это обычная правка старой недели
    out.push(apply(o.base, o, loadedMondays.has(mondayOf(o.base.date)) ? "orphan" : "edited", null));
  }
  for (const c of customs) out.push({ ...c, id: "custom:" + c.id, cancelled: false, origin: "custom", site: null, override: null, custom: c });
  return out.sort((a, b) => (a.date + a.startTime + a.subject).localeCompare(b.date + b.startTime + b.subject));
}

const shown = (l) => ({ ...l, id: l.lessonKey, cancelled: false, note: null, origin: "site", site: l, override: null, custom: null });

function apply(base, o, origin, site) {
  const pick = (k) => (o[k] ?? base[k]);
  return {
    ...base, id: base.lessonKey,
    date: pick("date"), startTime: pick("startTime"), endTime: pick("endTime"),
    building: pick("building"), room: pick("room"), address: pick("address"), teacher: pick("teacher"),
    cancelled: !!o.cancelled, note: o.note ?? null, origin, site, override: o, custom: null,
  };
}

/** «Оставить мою правку»: правка снова считается актуальной относительно новой версии с сайта. */
export const keepMine = (o, current) => ({ ...o, baseHash: current.contentHash, base: current, updatedAt: Date.now() });

export function nowAndNext(lessons, now = Date.now()) {
  const active = lessons.filter((l) => !l.cancelled);
  const current = active.find((l) => now >= instantOf(l.date, l.startTime) && now < instantOf(l.date, l.endTime)) ?? null;
  const next = active.find((l) => instantOf(l.date, l.startTime) > now) ?? null;
  return { current, next };
}

export const DEFAULT_ROAD = { mode: "bus", marginMin: 10, transferMin: 15, pairTransfers: {} };
export const transferKey = (a, b) => [a, b].sort().join(" ↔ ");

/**
 * Когда выходить: начало − дорога − запас. Первая пара дня — от дома, следующие — от предыдущего корпуса.
 * null — дорога не настроена или ехать не нужно.
 */
export function leaveFor(l, all, buildings, road = DEFAULT_ROAD) {
  if (!l.building) return null;
  const start = instantOf(l.date, l.startTime);
  const routes = buildings[l.building]?.routes || null;
  const prev = all
    .filter((p) => p.date === l.date && !p.cancelled && p.id !== l.id && p.endTime <= l.startTime)
    .sort((a, b) => a.endTime.localeCompare(b.endTime)).pop();
  if (!prev) {
    const travel = buildings[l.building]?.travelFromHomeMin;
    if (travel == null) return null;
    return { at: start - (travel + road.marginMin) * 60e3, fromHome: true, routes };
  }
  if (!prev.building || prev.building === l.building) return null;
  const travel = road.pairTransfers?.[transferKey(prev.building, l.building)] ?? road.transferMin;
  const at = start - (travel + road.marginMin) * 60e3;
  const prevEnd = instantOf(prev.date, prev.endTime);
  return { at: Math.max(at, prevEnd), fromHome: false, routes }; // раньше конца предыдущей пары не уйти
}

export const hhmm = (ms) => bishkek(ms).time;

/** «12 мин», «1 ч 25 мин» */
export function duration(ms) {
  const m = Math.max(0, Math.ceil(ms / 60e3));
  return m < 60 ? `${m} мин` : `${Math.floor(m / 60)} ч ${m % 60} мин`;
}

/**
 * Честная надпись «уже более N студентов»: число округляется вниз до красивого.
 * null — пока пользователей меньше 30, чтобы маленькая цифра не отпугивала.
 */
export function usersLabel(n) {
  if (!(n >= 30)) return null;
  const step = n >= 1000 ? 100 : n >= 100 ? 50 : 10;
  return Math.floor(n / step) * step;
}
