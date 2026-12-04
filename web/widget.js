// izyday — виджет расписания КГМА для приложения Scriptable (iPhone).
// Этот файл собран на сайте izyday: ниже ваши настройки и логика расписания. Править не нужно.
/*CONFIG*/
/*CORE*/

const C1 = new Color("#5b4bff"), C2 = new Color("#c057ff"), WHITE = Color.white(), SOFT = new Color("#ffffff", 0.8), CORAL = new Color("#ff6a4d");

/** Неделя с сервера; без интернета — последняя сохранённая копия. */
async function fetchWeek(week) {
  const fm = FileManager.local();
  const path = fm.joinPath(fm.cacheDirectory(), `izyday-${CONFIG.groupId}-${week}.json`);
  try {
    const r = new Request(`${CONFIG.api}/v1/schedule?group=${encodeURIComponent(CONFIG.groupId)}&week=${week}`);
    r.timeoutInterval = 15;
    const j = await r.loadJSON();
    if (Array.isArray(j.lessons)) { fm.writeString(path, JSON.stringify(j)); return j; }
  } catch (e) { /* нет сети — берём копию */ }
  return fm.fileExists(path) ? JSON.parse(fm.readString(path)) : null;
}

function text(stack, s, size, opts = {}) {
  const t = stack.addText(s);
  t.font = opts.bold ? Font.boldSystemFont(size) : Font.systemFont(size);
  t.textColor = opts.color ?? WHITE;
  t.lineLimit = opts.lines ?? 1;
  t.minimumScaleFactor = 0.7;
  return t;
}
function timer(stack, prefix, ms, size, color = WHITE) {
  const row = stack.addStack();
  row.centerAlignContent();
  text(row, prefix, size, { color });
  const d = row.addDate(new Date(ms));
  d.applyTimerStyle(); // живой отсчёт — ведёт сама iOS
  d.font = Font.boldSystemFont(size);
  d.textColor = color;
}
const place = (l) => [l.building, l.room].filter(Boolean).join(", ");

async function build() {
  const w = new ListWidget();
  const g = new LinearGradient();
  g.colors = [C1, C2]; g.locations = [0, 1];
  w.backgroundGradient = g;
  w.setPadding(14, 14, 14, 14);
  if (CONFIG.site) w.url = CONFIG.site;
  const small = config.widgetFamily === "small";

  const now = Date.now(), today = todayStr(now), monday = mondayOf(today);
  const weeks = (await Promise.all([monday, addDays(monday, 7)].map((m) => fetchWeek(isoWeek(m))))).filter(Boolean);
  const all = merge(weeks.flatMap((x) => x.lessons), CONFIG.overrides || {}, CONFIG.customs || [], new Set(weeks.map((x) => x.monday)), CONFIG.groupId);
  const { current, next } = nowAndNext(all, now);
  const nextToday = next && next.date === today ? next : null;
  const moments = [now + 15 * 60e3];

  text(w, "izyday · " + (CONFIG.groupTitle || ""), 11, { color: SOFT });
  w.addSpacer(6);

  if (!weeks.length) {
    text(w, "Нет данных", 16, { bold: true });
    text(w, "Откройте виджет с интернетом", 12, { color: SOFT, lines: 2 });
  } else if (current) {
    const end = instantOf(current.date, current.endTime);
    moments.push(end);
    text(w, "СЕЙЧАС · ДО " + current.endTime, 11, { bold: true, color: SOFT });
    text(w, current.subject, small ? 15 : 17, { bold: true, lines: 2 });
    if (place(current)) text(w, place(current), 12, { color: SOFT });
    w.addSpacer(4);
    timer(w, "осталось ", end, 13);
    if (!small && nextToday) {
      w.addSpacer(4);
      const lv = leaveFor(nextToday, all, CONFIG.buildings || {}, CONFIG.road);
      text(w, `Дальше ${nextToday.startTime} · ${nextToday.subject}${lv ? " · выйти в " + hhmm(lv.at) : ""}`, 12, { color: SOFT });
    }
  } else if (nextToday) {
    const start = instantOf(nextToday.date, nextToday.startTime);
    const lv = leaveFor(nextToday, all, CONFIG.buildings || {}, CONFIG.road);
    moments.push(start);
    if (lv) moments.push(lv.at);
    text(w, "СЛЕДУЮЩАЯ · " + nextToday.startTime, 11, { bold: true, color: SOFT });
    text(w, nextToday.subject, small ? 15 : 17, { bold: true, lines: 2 });
    if (place(nextToday)) text(w, place(nextToday), 12, { color: SOFT });
    w.addSpacer(4);
    if (lv && lv.at > now) {
      text(w, "Выйти в " + hhmm(lv.at) + (lv.routes && !small ? " · " + lv.routes : ""), 13, { bold: true, color: CORAL });
      timer(w, "через ", lv.at, 12, SOFT);
    } else timer(w, "через ", start, 13);
  } else {
    text(w, "Пар сегодня больше нет", small ? 15 : 17, { bold: true, lines: 2 });
    if (next) {
      const tomorrow = next.date === addDays(today, 1);
      const wd = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"][dow(next.date)];
      text(w, `${tomorrow ? "Завтра" : wd + " " + next.date.slice(8) + "." + next.date.slice(5, 7)} первая в ${next.startTime}`, 13, { color: SOFT, lines: 2 });
      if (!small) text(w, next.subject, 12, { color: SOFT });
    } else text(w, "Впереди пар не видно", 13, { color: SOFT });
  }
  // перерисоваться к ближайшему важному моменту (iOS может немного сдвинуть)
  w.refreshAfterDate = new Date(Math.min(...moments.filter((m) => m > now + 60e3)));
  return w;
}

const widget = await build();
if (config.runsInWidget) Script.setWidget(widget);
else await widget.presentMedium();
Script.complete();
