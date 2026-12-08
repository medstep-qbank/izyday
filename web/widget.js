// izyday — виджет расписания КГМА для приложения Scriptable (iPhone).
// Этот файл собран на сайте izyday: ниже ваши настройки и логика расписания. Править не нужно.
/*CONFIG*/
/*CORE*/

// Стиль iOS 26: тёмно-синее «стекло», полупрозрачные плашки с тонкой светлой кромкой
const HERO = ["#0a0f24", "#141b3d", "#1e2a5a"], CALM = HERO;
const WHITE = Color.white(), SOFT = new Color("#ffffff", 0.72), GLASS = new Color("#ffffff", 0.12), EDGE = new Color("#ffffff", 0.22), CORAL = new Color("#ff7a45");
const F = {
  label: () => Font.boldRoundedSystemFont(10),
  title: (s) => Font.heavyRoundedSystemFont(s),
  big: (s) => Font.heavyRoundedSystemFont(s),
  body: (s) => Font.mediumRoundedSystemFont(s),
  bold: (s) => Font.boldRoundedSystemFont(s),
};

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

// ---------- кирпичики ----------
function gradient(colors) {
  const g = new LinearGradient();
  g.colors = colors.map((c) => new Color(c));
  g.locations = colors.map((_, i) => i / (colors.length - 1));
  g.startPoint = new Point(0, 0);
  g.endPoint = new Point(1, 1);
  return g;
}
function txt(stack, s, font, color = WHITE, lines = 1) {
  const t = stack.addText(s);
  t.font = font; t.textColor = color; t.lineLimit = lines; t.minimumScaleFactor = 0.6;
  return t;
}
/** Полупрозрачная плашка-метка, как «СЛЕДУЮЩАЯ ПАРА · 07:40» на сайте. */
function pill(stack, s, bg = GLASS, font = F.label()) {
  const p = stack.addStack();
  p.backgroundColor = bg; p.cornerRadius = 10; p.setPadding(3, 8, 3, 8);
  if (bg === GLASS) { p.borderColor = EDGE; p.borderWidth = 1; }
  txt(p, s, font);
  return p;
}
function symbol(stack, name, size, color = SOFT) {
  const sym = SFSymbol.named(name);
  if (!sym) return;
  sym.applyFont(Font.systemFont(size));
  const img = stack.addImage(sym.image);
  img.imageSize = new Size(size, size); img.tintColor = color;
}
function placeRow(stack, l, size) {
  const p = [l.building, l.room].filter(Boolean).join(", ");
  if (!p) return;
  const row = stack.addStack();
  row.centerAlignContent(); row.spacing = 3;
  symbol(row, "mappin.and.ellipse", size);
  txt(row, p, F.body(size), SOFT);
}
/** Живой отсчёт (ведёт сама iOS) с подписью. */
function countdown(stack, ms, size, caption) {
  const row = stack.addStack();
  row.bottomAlignContent(); row.spacing = 6;
  const d = row.addDate(new Date(ms));
  d.applyTimerStyle(); d.font = F.big(size); d.textColor = WHITE; d.minimumScaleFactor = 0.6;
  if (caption) txt(row, caption, F.body(Math.round(size * 0.42)), SOFT);
}
/** Полоса прогресса пары — рисуем картинкой. */
function progress(stack, part, width) {
  const h = 6, ctx = new DrawContext();
  ctx.size = new Size(width, h); ctx.opaque = false; ctx.respectScreenScale = true;
  const bar = (w, color) => { const p = new Path(); p.addRoundedRect(new Rect(0, 0, w, h), h / 2, h / 2); ctx.addPath(p); ctx.setFillColor(color); ctx.fillPath(); };
  bar(width, GLASS);
  bar(Math.max(h, width * Math.min(1, Math.max(0, part))), WHITE);
  const img = stack.addImage(ctx.getImage());
  img.imageSize = new Size(width, h);
}
/** Оранжевая плашка «Выйти в 07:00 / через 12:34». */
function leavePill(stack, lv, now, compact) {
  const p = stack.addStack();
  p.backgroundColor = CORAL; p.cornerRadius = 11; p.setPadding(5, 9, 5, 9); p.layoutVertically();
  txt(p, "Выйти в " + hhmm(lv.at), F.bold(compact ? 12 : 13));
  if (lv.at > now) {
    const r = p.addStack(); r.spacing = 3;
    txt(r, "через", F.body(10), SOFT);
    const d = r.addDate(new Date(lv.at)); d.applyTimerStyle(); d.font = F.bold(10); d.textColor = SOFT;
  }
}
function header(w, label, compact) {
  const top = w.addStack();
  top.centerAlignContent();
  pill(top, label.toUpperCase());
  top.addSpacer();
  if (!compact) txt(top, "izyday", F.bold(11), SOFT);
}

// ---------- сам виджет ----------
async function build() {
  const fam = config.widgetFamily || "medium";
  const small = fam === "small", large = fam === "large", lock = fam.startsWith("accessory");
  const now = Date.now(), today = todayStr(now), monday = mondayOf(today);
  const weeks = (await Promise.all([monday, addDays(monday, 7)].map((m) => fetchWeek(isoWeek(m))))).filter(Boolean);
  const all = merge(weeks.flatMap((x) => x.lessons), CONFIG.overrides || {}, CONFIG.customs || [], new Set(weeks.map((x) => x.monday)), CONFIG.groupId);
  const { current, next } = nowAndNext(all, now);
  const nextToday = next && next.date === today ? next : null;
  const leaveOf = (l) => leaveFor(l, all, CONFIG.buildings || {}, CONFIG.road);
  const moments = [now + 15 * 60e3];

  const w = new ListWidget();
  if (CONFIG.site) w.url = CONFIG.site;

  // экран блокировки: только текст, система сама красит
  if (lock) {
    const l = current || nextToday;
    if (!l) txt(w, next ? `Завтра ${next.startTime} · ${next.subject}` : "Пар нет", F.bold(13), WHITE, 3);
    else {
      txt(w, (current ? "Сейчас · до " + current.endTime : "Далее · " + l.startTime), F.bold(12));
      txt(w, l.subject, F.body(13), WHITE, 1);
      const lv = !current && leaveOf(l);
      if (lv) txt(w, "Выйти в " + hhmm(lv.at), F.bold(13));
      moments.push(instantOf(l.date, current ? l.endTime : l.startTime));
    }
    w.refreshAfterDate = new Date(Math.min(...moments.filter((m) => m > now + 60e3)));
    return w;
  }

  // средний виджет невысокий: название в 2 строки + крупный отсчёт должны поместиться (на iPhone «3:10:21» обрезался)
  w.setPadding(large ? 16 : 12, 14, large ? 16 : 12, 14);
  const titleSize = small ? 14 : large ? 18 : 16, bigSize = small ? 22 : large ? 32 : 24;

  if (!weeks.length) {
    w.backgroundGradient = gradient(HERO);
    header(w, "izyday", small);
    w.addSpacer();
    txt(w, "Нет данных", F.title(titleSize));
    txt(w, "Откройте виджет, когда будет интернет", F.body(12), SOFT, 2);
  } else if (current) {
    const s = instantOf(current.date, current.startTime), e = instantOf(current.date, current.endTime);
    moments.push(e);
    w.backgroundGradient = gradient(HERO);
    header(w, "● Сейчас · до " + current.endTime, small);
    w.addSpacer(large ? 8 : 4);
    txt(w, current.subject, F.title(titleSize), WHITE, 2);
    w.addSpacer(2);
    placeRow(w, current, small ? 10 : 12);
    w.addSpacer();
    countdown(w, e, bigSize, small ? "" : "осталось");
    w.addSpacer(6);
    progress(w, (now - s) / (e - s), small ? 120 : 290);
    if (!small && nextToday) {
      w.addSpacer(6);
      const lv = leaveOf(nextToday);
      txt(w, `Дальше ${nextToday.startTime} · ${nextToday.subject}${lv ? " · выйти в " + hhmm(lv.at) : ""}`, F.body(11), SOFT);
    }
  } else if (nextToday) {
    const start = instantOf(nextToday.date, nextToday.startTime), lv = leaveOf(nextToday);
    moments.push(start);
    if (lv) moments.push(lv.at);
    w.backgroundGradient = gradient(HERO);
    header(w, "Следующая · " + nextToday.startTime, small);
    w.addSpacer(large ? 8 : 4);
    txt(w, nextToday.subject, F.title(titleSize), WHITE, 2);
    w.addSpacer(2);
    placeRow(w, nextToday, small ? 10 : 12);
    w.addSpacer();
    if (lv && lv.at > now - 60e3) {
      const row = w.addStack();
      row.centerAlignContent(); row.spacing = 8;
      leavePill(row, lv, now, small);
      if (!small && lv.routes) pill(row, lv.routes, GLASS, F.bold(12));
      if (!small) { row.addSpacer(); countdown(row, start, 22, ""); }
    } else countdown(w, start, bigSize, small ? "" : "до начала");
  } else {
    w.backgroundGradient = gradient(CALM);
    header(w, "Свободно", small);
    w.addSpacer(large ? 8 : 4);
    txt(w, all.some((l) => l.date === today) ? "Пар больше нет 🎉" : "Сегодня пар нет 🌿", F.title(titleSize), WHITE, 2);
    w.addSpacer();
    if (next) {
      const wd = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"][dow(next.date)];
      const when = next.date === addDays(today, 1) ? "Завтра" : `${wd} ${next.date.slice(8)}.${next.date.slice(5, 7)}`;
      txt(w, `${when} первая в ${next.startTime}`, F.bold(small ? 12 : 14));
      if (!small) txt(w, next.subject, F.body(12), SOFT);
    } else txt(w, "Впереди пар не видно", F.body(13), SOFT);
  }

  // большой виджет: остальные пары дня лентой
  if (large && weeks.length) {
    const rest = all.filter((l) => l.date === today && instantOf(l.date, l.endTime) > now && l !== current && l !== nextToday);
    if (rest.length) {
      w.addSpacer(12);
      txt(w, "ПОТОМ СЕГОДНЯ", F.label(), SOFT);
      w.addSpacer(4);
      for (const l of rest.slice(0, 4)) {
        const row = w.addStack();
        row.backgroundColor = GLASS; row.borderColor = EDGE; row.borderWidth = 1;
        row.cornerRadius = 12; row.setPadding(6, 10, 6, 10); row.spacing = 10; row.centerAlignContent();
        txt(row, l.startTime, F.bold(13));
        const col = row.addStack(); col.layoutVertically();
        txt(col, l.subject + (l.cancelled ? " (отменена)" : ""), F.bold(12));
        const p = [l.building, l.room].filter(Boolean).join(", ");
        if (p) txt(col, p, F.body(10), SOFT);
        row.addSpacer();
        w.addSpacer(5);
      }
    }
  }

  // перерисоваться к ближайшему важному моменту (iOS может немного сдвинуть)
  w.refreshAfterDate = new Date(Math.min(...moments.filter((m) => m > now + 60e3)));
  return w;
}

const widget = await build();
if (config.runsInWidget) Script.setWidget(widget);
else await widget.presentMedium();
Script.complete();
