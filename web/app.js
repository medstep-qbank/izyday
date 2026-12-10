// Веб-версия izyday (PWA). Экраны собираются строками HTML; все данные с сайта экранируются через esc().
import { todayStr, addDays, dow, mondayOf, instantOf, nowAndNext, leaveFor, keepMine, hhmm, duration, bishkek, transferKey, DEFAULT_ROAD, usersLabel } from "./core.js";
import { state, persist, lessons, buildingInfo, loadMeta, sync, chooseGroup, pingDaily, APK_URL, API } from "./store.js";

const $app = document.getElementById("app");
const ui = { tab: "today", weekOffset: 0, day: null, sheet: null, picker: null, syncing: false, error: null, started: false };

// ---------- утилиты ----------
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
const MONTHS = ["января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"];
const MON_S = ["янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек"];
const DAYS = ["понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье"];
const DAYS_S = ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"];
const dayTitle = (d) => `${DAYS[dow(d)]}, ${+d.slice(8)} ${MONTHS[+d.slice(5, 7) - 1]}`;
const shortDate = (d) => `${+d.slice(8)} ${MON_S[+d.slice(5, 7) - 1]}`;
const place = (l) => [l.building, l.room].filter(Boolean).join(", ");
const isIOS = /iPhone|iPad|iPod/.test(navigator.userAgent);
const isAndroid = /Android/.test(navigator.userAgent);
const standalone = matchMedia("(display-mode: standalone)").matches || navigator.standalone;

const I = (name) => `<svg class="i" viewBox="0 0 24 24">${{
  today: '<rect x="3" y="4" width="18" height="17" rx="4"/><path d="M8 2v4M16 2v4M3 10h18"/><circle cx="12" cy="15" r="1.6" fill="currentColor"/>',
  week: '<rect x="3" y="4" width="18" height="17" rx="4"/><path d="M8 2v4M16 2v4M3 10h18M8 14h.01M12 14h.01M16 14h.01M8 18h.01M12 18h.01"/>',
  pin: '<path d="M12 21s-7-6.2-7-11.5A7 7 0 0 1 19 9.5C19 14.8 12 21 12 21z"/><circle cx="12" cy="9.5" r="2.5"/>',
  gear: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>',
  plus: '<path d="M12 5v14M5 12h14"/>', left: '<path d="M15 18l-6-6 6-6"/>', right: '<path d="M9 18l6-6-6-6"/>',
  refresh: '<path d="M21 12a9 9 0 1 1-2.6-6.4L21 8"/><path d="M21 3v5h-5"/>', route: '<circle cx="6" cy="19" r="2"/><circle cx="18" cy="5" r="2"/><path d="M8 19h8.5a3.5 3.5 0 0 0 0-7h-9a3.5 3.5 0 0 1 0-7H16"/>',
  walk: '<circle cx="13" cy="4" r="2"/><path d="M10 21l2-6 3 3v3M8 12l2-4 4 1 2 3 3 1M10 8l-2 9"/>', bus: '<rect x="4" y="3" width="16" height="14" rx="3"/><path d="M4 10h16M8 21v-4M16 21v-4M8 14h.01M16 14h.01"/>',
  taxi: '<path d="M5 17h14l-1.5-6.5A2 2 0 0 0 15.6 9H8.4a2 2 0 0 0-1.9 1.5L5 17zM9 9l1-3h4l1 3"/><circle cx="8" cy="17" r="2"/><circle cx="16" cy="17" r="2"/>',
  car: '<path d="M3 16v-3l2-5h14l2 5v3"/><circle cx="7" cy="16" r="2"/><circle cx="17" cy="16" r="2"/><path d="M3 13h18"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>', edit: '<path d="M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z"/>',
  phone: '<rect x="6" y="2" width="12" height="20" rx="3"/><path d="M11 18h2"/>', widget: '<rect x="3" y="3" width="8" height="8" rx="2"/><rect x="13" y="3" width="8" height="8" rx="2"/><rect x="3" y="13" width="18" height="8" rx="2"/>',
  share: '<path d="M12 3v13M7 8l5-5 5 5"/><path d="M5 12v7a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-7"/>', check: '<path d="M20 6L9 17l-5-5"/>',
}[name]}</svg>`;
const MODES = { walk: ["Пешком", "walk"], bus: ["Автобус", "bus"], taxi: ["Такси", "taxi"], car: ["Машина", "car"] };

function toast(text) {
  const t = document.createElement("div");
  t.className = "toast"; t.textContent = text; document.body.append(t);
  setTimeout(() => t.remove(), 2600);
}

function greeting() {
  const h = +bishkek().time.slice(0, 2);
  return h < 5 ? "Доброй ночи" : h < 12 ? "Доброе утро" : h < 18 ? "Добрый день" : "Добрый вечер";
}

function typeTag(l) {
  if (l.origin === "custom") return `<span class="tag t-own">своя пара</span>`;
  const t = (l.lessonType || "").toLowerCase();
  return t ? `<span class="tag ${t.startsWith("лек") ? "t-lec" : "t-pr"}">${esc(l.lessonType)}</span>` : "";
}
function badges(l) {
  return [
    typeTag(l),
    l.cancelled && `<span class="tag t-off">отменена</span>`,
    l.origin === "edited" && `<span class="tag t-edit">изменено мной</span>`,
    l.origin === "conflict" && `<span class="tag t-warn">⚠ на сайте изменилось</span>`,
    l.origin === "orphan" && `<span class="tag t-orphan">перенесённая мной</span>`,
    l.isExam && `<span class="tag t-off">экзамен</span>`,
  ].filter(Boolean).join("");
}

// ---------- экраны ----------
function render() {
  if (!state.settings.groupId) { $app.innerHTML = ui.started || ui.picker ? pickerView() : landingView(); return; }
  const body = { today: todayView, week: weekView, places: placesView, settings: settingsView }[ui.tab]();
  $app.innerHTML = `<div class="wrap">${body}</div>${tabsView()}${ui.sheet ? sheetView() : ""}`;
}

function tabsView() {
  const t = (id, icon, label) => `<button class="${ui.tab === id ? "on" : ""}" data-a="tab" data-v="${id}">${I(icon)}${label}</button>`;
  return `<nav class="tabs">${t("today", "today", "Сегодня")}${t("week", "week", "Неделя")}${t("places", "pin", "Корпуса")}${t("settings", "gear", "Ещё")}</nav>`;
}

function statusBanners() {
  const out = [];
  const last = state.settings.lastSync;
  if (state.meta?.announcement) out.push(`<div class="banner">📣 <div>${esc(state.meta.announcement)}</div></div>`);
  if (ui.error) out.push(`<div class="banner err">Не удалось обновить: ${esc(ui.error)}</div>`);
  if (last && Date.now() - last > 8 * 864e5) out.push(`<div class="banner warn">Расписание старше 8 дней — подключитесь к интернету и обновите.</div>`);
  if (isIOS && !standalone) out.push(`<div class="banner">${I("share")}<div>Добавьте izyday на экран «Домой»: <b>Поделиться → На экран «Домой»</b>. Будет как приложение и заработает без интернета.</div></div>`);
  return out.join("");
}

function header(title, sub) {
  return `<div class="top"><div><div class="hello">${title}</div><div class="sub">${sub}</div></div>
    <button class="icon-btn ${ui.syncing ? "spin" : ""}" data-a="sync" aria-label="Обновить">${I("refresh")}</button></div>`;
}

function todayView() {
  const all = lessons(), now = Date.now(), today = todayStr(now);
  const { current, next } = nowAndNext(all, now);
  const nextToday = next?.date === today ? next : null;
  const todays = all.filter((l) => l.date === today);
  const last = state.settings.lastSync;
  let hero;
  if (current) {
    const s = instantOf(current.date, current.startTime), e = instantOf(current.date, current.endTime);
    hero = `<div class="hero" data-a="open" data-v="${esc(current.id)}">
      <span class="label"><span class="live"></span>Сейчас идёт</span>
      <h2>${esc(current.subject)}</h2>
      ${place(current) ? `<div class="place">${I("pin")}${esc(place(current))}</div>` : ""}
      <div class="big num"><b>${duration(e - now)}</b><span>до ${current.endTime}</span></div>
      <div class="bar"><i style="width:${Math.min(100, Math.round(((now - s) / (e - s)) * 100))}%"></i></div></div>`;
  } else if (nextToday) hero = nextHero(nextToday, all, now, "Следующая пара");
  else {
    const nd = next && (next.date === addDays(today, 1) ? "Завтра" : dayTitle(next.date).replace(/^./, (c) => c.toUpperCase()));
    hero = `<div class="hero calm"><span class="label">Свободно</span>
      <h2>${todays.length ? "Пар сегодня больше нет 🎉" : "Сегодня пар нет 🌿"}</h2>
      <div class="place">${next ? `${nd} первая в <b>&nbsp;${next.startTime}</b>&nbsp;· ${esc(next.subject)}` : "Впереди пар не видно"}</div></div>`;
  }
  const after = current && nextToday ? `<h3 class="section">Дальше</h3>${nextMini(nextToday, all, now)}` : current ? `<p class="sub" style="margin:12px 4px">Это последняя пара сегодня.</p>` : "";

  return `${header(greeting(), `${dayTitle(today)} · <span class="chip">${esc(state.settings.groupTitle)}</span>`)}
    ${statusBanners()}${hero}${after}
    <h3 class="section">Сегодня <span class="sub">${last ? "обновлено " + hhmm(last) : ""}</span></h3>
    ${timeline(todays, now) || `<div class="empty"><div class="emoji">☕️</div>На сегодня пар нет</div>`}`;
}

function nextHero(l, all, now, label) {
  const leave = leaveFor(l, all, state.buildings, state.settings.road);
  const start = instantOf(l.date, l.startTime);
  return `<div class="hero" data-a="open" data-v="${esc(l.id)}"><span class="label">${label} · ${l.startTime}</span>
    <h2>${esc(l.subject)}</h2>${place(l) ? `<div class="place">${I("pin")}${esc(place(l))}</div>` : ""}
    <div class="big num"><b>${duration(start - now)}</b><span>до начала</span></div>
    ${leave || l.address ? `<div class="leave">${leave ? `<span class="pill-accent">${I(MODES[state.settings.road.mode]?.[1] ?? "bus")}<span>Выйти в ${hhmm(leave.at)}<small>${leave.at > now ? "через " + duration(leave.at - now) : "пора выходить!"}</small></span></span>` : ""}
      ${l.address ? `<button class="pill-ghost" data-a="route" data-v="${esc(l.address)}">${I("route")}Маршрут</button>` : ""}
      ${leave?.routes ? `<button class="pill-ghost" data-a="bus">🚌 ${esc(leave.routes)} · где он?</button>` : ""}</div>` : ""}</div>`;
}

function nextMini(l, all, now) {
  const leave = leaveFor(l, all, state.buildings, state.settings.road);
  return `<button class="card next-mini" style="width:100%;text-align:left" data-a="open" data-v="${esc(l.id)}">
    <div class="t num">${l.startTime}</div><div style="flex:1"><b>${esc(l.subject)}</b><div class="sub">${esc(place(l))}</div>
    ${leave ? `<div style="color:var(--accent);font-weight:800;margin-top:4px">Выйти в ${hhmm(leave.at)}</div>` : ""}</div></button>`;
}

function timeline(list, now) {
  return list.length ? `<div class="tl">${list.map((l) => {
    const s = instantOf(l.date, l.startTime), e = instantOf(l.date, l.endTime);
    const cls = l.cancelled || e <= now ? "past" : s <= now ? "now" : "";
    return `<div class="tl-item ${cls}"><div class="tl-time num">${l.startTime}<small>${l.endTime}</small></div><div class="tl-rail"><span class="tl-dot"></span></div>
      <button class="lesson ${l.cancelled ? "cancelled" : ""}" data-a="open" data-v="${esc(l.id)}"><div class="ttl">${esc(l.subject)}</div>
      ${place(l) ? `<div class="meta">${I("pin")}${esc(place(l))}</div>` : ""}<div class="tags">${badges(l)}</div></button></div>`;
  }).join("")}</div>` : "";
}

function weekView() {
  const today = todayStr(), monday = addDays(mondayOf(today), 7 * ui.weekOffset);
  const all = lessons();
  const sel = ui.day && ui.day >= monday && ui.day <= addDays(monday, 6) ? ui.day : ui.weekOffset === 0 ? (dow(today) === 6 ? monday : today) : monday;
  const week = Object.values(state.weeks).find((w) => w.monday === monday);
  const days = [0, 1, 2, 3, 4, 5].map((i) => addDays(monday, i));
  const dayList = all.filter((l) => l.date === sel);
  return `${header("Неделя", `${shortDate(monday)} – ${shortDate(addDays(monday, 5))}`)}
    <div class="week-head"><button class="icon-btn" data-a="wk" data-v="-1" aria-label="Предыдущая неделя">${I("left")}</button>
      ${ui.weekOffset ? `<button class="chip" data-a="wk" data-v="0">Эта неделя</button>` : `<b>Эта неделя</b>`}
      <button class="icon-btn" data-a="wk" data-v="1" aria-label="Следующая неделя">${I("right")}</button></div>
    <div class="days">${days.map((d) => {
      const n = all.filter((l) => l.date === d && !l.cancelled).length;
      return `<button class="day ${d === sel ? "sel" : ""} ${d === today ? "today" : ""}" data-a="day" data-v="${d}"><small>${DAYS_S[dow(d)]}</small><b class="num">${+d.slice(8)}</b><i>${"•".repeat(Math.min(n, 4))}</i></button>`;
    }).join("")}</div>
    <h3 class="section">${dayTitle(sel).replace(/^./, (c) => c.toUpperCase())}</h3>
    ${timeline(dayList, Date.now()) || `<div class="empty"><div class="emoji">${week ? "🌿" : "📭"}</div>${esc(week?.message || (week ? "В этот день пар нет" : "Эта неделя ещё не загружена"))}</div>`}
    <button class="fab" data-a="add" data-v="${sel}" aria-label="Добавить пару">${I("plus")}</button>`;
}

function placesView() {
  const names = [...new Set([...lessons().map((l) => l.building).filter(Boolean), ...Object.keys(state.buildings)])].sort((a, b) => a.localeCompare(b, "ru"));
  return `${header("Корпуса", "Адреса, время в пути и маршруты")}
    ${names.length ? `<div class="list">${names.map((n) => {
      const b = buildingInfo(n);
      const sub = [b.address || "адрес не указан", b.travelFromHomeMin != null && `${b.travelFromHomeMin} мин из дома`, b.routes].filter(Boolean).join(" · ");
      return `<button class="item" data-a="bld" data-v="${esc(n)}"><span class="ava ${b.address ? "mint" : ""}">${I("pin")}</span><span class="grow"><b>${esc(n)}</b><small>${esc(sub)}</small></span>${I("right")}</button>`;
    }).join("")}</div>` : `<div class="empty"><div class="emoji">🏛</div>Корпуса появятся после загрузки расписания</div>`}`;
}

function settingsView() {
  const r = state.settings.road;
  return `${header("Ещё", "Настройки и виджет")}
    <div class="list">
      <button class="item" data-a="change-group"><span class="ava">${I("week")}</span><span class="grow"><b>Группа</b><small>${esc(state.settings.groupTitle)}</small></span>${I("right")}</button>
      <button class="item" data-a="road"><span class="ava coral">${I(MODES[r.mode]?.[1] ?? "bus")}</span><span class="grow"><b>Дорога</b><small>${MODES[r.mode]?.[0] ?? ""} · запас ${r.marginMin} мин · переезд ${r.transferMin} мин</small></span>${I("right")}</button>
    </div>
    <div class="list">
      <button class="item" data-a="widget-ios"><span class="ava">${I("widget")}</span><span class="grow"><b>Виджет для iPhone</b><small>Сейчас и следующая пара на главном экране</small></span>${I("right")}</button>
      <a class="item" href="${APK_URL}" style="color:inherit;text-decoration:none"><span class="ava mint">${I("phone")}</span><span class="grow"><b>Приложение для Android</b><small>С виджетом и уведомлениями — скачать APK</small></span>${I("right")}</a>
    </div>
    <p class="sub" style="padding:0 6px">izyday — бесплатно. Расписание берётся с открытого сайта академии; если там ошибка — исправьте пару у себя.<br>Вопросы и предложения: <a href="https://t.me/${esc(state.meta?.contactTelegram || "errrrmek")}">Telegram @${esc(state.meta?.contactTelegram || "errrrmek")}</a></p>`;
}

function landingView() {
  return `<div class="wrap landing">
    <div class="logo"><span class="mark">${I("today")}</span>izyday</div>
    <h1>Расписание КГМА — <em>всегда под рукой</em></h1>
    ${usersLabel(state.meta?.users?.month) ? `<div class="chip" style="margin:-2px 0 14px">🎓 Уже более ${usersLabel(state.meta.users.month)} студентов КГМА пользуются izyday</div>` : ""}
    <div class="feat"><div>${I("clock")}Что сейчас, что дальше и где</div><div>${I("bus")}Подскажет, когда выходить</div><div>${I("edit")}Сайт ошибся — исправь пару сам</div><div>${I("check")}Бесплатно, работает без интернета</div></div>
    <div class="preview"><div class="hero"><span class="label">Следующая пара · 10:10</span><h2>Нормальная анатомия</h2><div class="place">${I("pin")}Морфо.корпус, ауд. 202</div>
      <div class="leave"><span class="pill-accent">${I("bus")}Выйти в 09:40</span><span class="pill-ghost">№7, №265</span></div></div></div>
    <button class="btn primary" data-a="start">Выбрать группу</button>
    ${isAndroid ? `<a class="btn soft" href="${APK_URL}" style="color:inherit;text-decoration:none">${I("phone")}Приложение для Android с виджетом</a>` : ""}
    ${isIOS && !standalone ? `<p class="sub" style="text-align:center">На iPhone: ${I("share")} Поделиться → На экран «Домой»</p>` : ""}</div>`;
}

function pickerView() {
  const p = ui.picker ?? {};
  const m = state.meta;
  if (!m) return `<div class="wrap landing" style="text-align:center">${ui.error ? `<div class="emoji" style="font-size:44px">📡</div><p>Для первой загрузки нужен интернет</p><p class="sub">${esc(ui.error)}</p><button class="btn primary" data-a="start">Повторить</button>` : `<p class="sub">Загрузка…</p>`}</div>`;
  const back = state.settings.groupId || p.faculty ? `<button class="back" data-a="pick-back">${I("left")}Назад</button>` : "";
  const f = m.faculties.find((x) => x.id === p.faculty);
  if (!f) return `<div class="wrap">${back}<div class="hello">Факультет</div><div class="sub" style="margin-bottom:16px">Выберите свой</div>
    <div class="list">${[...m.faculties].sort((a, b) => a.name.localeCompare(b.name, "ru")).map((x) =>
      `<button class="item" data-a="pick-f" data-v="${esc(x.id)}"><span class="ava">${esc(x.short.slice(0, 3))}</span><span class="grow"><b>${esc(x.name)}</b></span>${I("right")}</button>`).join("")}</div></div>`;
  const c = f.courses.find((x) => x.course === p.course);
  if (!c) return `<div class="wrap">${back}<div class="hello">${esc(f.name)}</div><div class="sub" style="margin-bottom:16px">Курс</div>
    <div class="grid-groups">${f.courses.map((x) => `<button data-a="pick-c" data-v="${x.course}">${x.course}</button>`).join("")}</div></div>`;
  return `<div class="wrap">${back}<div class="hello">${c.course} курс</div><div class="sub" style="margin-bottom:16px">${esc(f.name)} · группа</div>
    <div class="grid-groups">${c.groups.map((g) => `<button data-a="pick-g" data-v="${esc(g.id)}" data-t="${esc(`${f.short} · ${c.course} курс · гр. ${g.name}`)}">${esc(g.name)}</button>`).join("")}</div></div>`;
}

// ---------- выдвижные панели ----------
const findLesson = (id) => lessons().find((l) => l.id === id);

function sheetView() {
  const s = ui.sheet;
  const content = { lesson: lessonSheet, edit: editSheet, bld: buildingSheet, road: roadSheet, widget: widgetSheet }[s.kind](s);
  return `<div class="sheet-bg" data-a="close"></div><div class="sheet" role="dialog"><div class="grab"></div>${content}</div>`;
}

function lessonSheet({ id }) {
  const l = findLesson(id);
  if (!l) return `<p>Пара не найдена</p>`;
  const all = lessons();
  const leave = !l.cancelled && leaveFor(l, all, state.buildings, state.settings.road);
  const row = (k, v) => (v ? `<div class="row"><div class="k">${k}</div><div>${v}</div></div>` : "");
  const site = l.site;
  return `<h2>${esc(l.subject)}</h2><div class="tags">${badges(l)}</div>
    ${l.origin === "conflict" ? `<div class="conflict"><b>Сайт изменил эту пару после вашей правки.</b><br>Сейчас на сайте: ${esc(dayTitle(site.date))}, ${site.startTime}–${site.endTime}, ${esc(place(site))}
      <div class="btn-row" style="margin-top:10px"><button class="btn primary" data-a="keep" data-v="${esc(l.id)}">Оставить мою</button><button class="btn soft" data-a="reset" data-v="${esc(l.id)}">Принять сайт</button></div></div>` : ""}
    ${l.origin === "orphan" ? `<div class="conflict">Этой пары больше нет на сайте — показана ваша версия.</div>` : ""}
    <div class="rows">${row("Когда", `${esc(dayTitle(l.date))}, <b class="num">${l.startTime}–${l.endTime}</b>`)}
      ${row("Выйти", leave ? `<b style="color:var(--accent)">в ${hhmm(leave.at)}</b>${leave.routes ? " · " + esc(leave.routes) : ""}` : "")}
      ${row("Где", esc(place(l)))}${row("Адрес", esc(l.address))}${row("Преподаватель", esc(l.teacher))}
      ${row("Тема", esc(l.topic))}${row("Заметка", esc(l.note))}${row("На сайте", esc((l.site ?? l.override?.base)?.rawText))}
      ${l.site?.stream ? row("Поток", `${l.site.stream.length} групп`) : ""}</div>
    <button class="btn primary" data-a="edit" data-v="${esc(l.id)}">${I("edit")}Изменить</button>
    ${l.address ? `<button class="btn soft" data-a="route" data-v="${esc(l.address)}">${I("route")}Маршрут в 2ГИС</button>` : ""}
    ${leave?.routes ? `<button class="btn soft" data-a="bus">🚌 Где сейчас ${esc(leave.routes)} — «Мой город»</button>` : ""}
    ${l.override ? `<button class="btn danger" data-a="reset" data-v="${esc(l.id)}">Сбросить мою правку</button>` : ""}
    ${l.custom ? `<button class="btn danger" data-a="del-custom" data-v="${l.custom.id}">Удалить пару</button>` : ""}`;
}

function editSheet({ id, date }) {
  const l = id ? findLesson(id) : null;
  const custom = !l || l.origin === "custom";
  const v = (k, d = "") => esc(l?.[k] ?? d);
  const f = (name, label, value, type = "text") => `<label class="f"><span>${label}</span><input class="in" name="${name}" type="${type}" value="${value}"></label>`;
  return `<h2>${l ? "Правка пары" : "Новая пара"}</h2>
    <form data-form="${l ? "edit" : "new"}" data-v="${esc(id ?? "")}">
      ${custom ? f("subject", "Предмет", v("subject")) + f("lessonType", "Тип (лекция, практика…)", v("lessonType")) : `<p class="sub">${esc(l.subject)}</p>`}
      ${f("date", "Дата", l?.date ?? date, "date")}
      <div class="two">${f("startTime", "Начало", v("startTime"), "time")}${f("endTime", "Конец", v("endTime"), "time")}</div>
      ${f("building", "Корпус", v("building"))}${f("room", "Аудитория", v("room"))}
      ${f("address", "Адрес", esc(l?.override?.address ?? l?.custom?.address ?? ""))}${f("teacher", "Преподаватель", v("teacher"))}${f("note", "Заметка", v("note"))}
      ${custom ? "" : `<label class="check"><input type="checkbox" name="cancelled" ${l.cancelled ? "checked" : ""}>Пару отменили</label>`}
      <div class="err-text" id="form-err"></div>
      <button class="btn primary" type="submit">Сохранить</button><button class="btn soft" type="button" data-a="close">Отмена</button></form>`;
}

function buildingSheet({ name }) {
  const b = buildingInfo(name);
  return `<h2>${esc(name)}</h2><form data-form="bld" data-v="${esc(name)}">
    <label class="f"><span>Адрес</span><input class="in" name="address" value="${esc(b.address)}" placeholder="улица, дом"></label>
    <div class="two"><label class="f"><span>Из дома, мин</span><input class="in" name="travel" inputmode="numeric" value="${esc(b.travelFromHomeMin ?? "")}"></label>
    <label class="f"><span>Маршруты</span><input class="in" name="routes" value="${esc(b.routes ?? "")}" placeholder="№7, №265"></label></div>
    <button class="btn primary" type="submit">Сохранить</button>${b.address ? `<button class="btn soft" type="button" data-a="route" data-v="${esc(b.address)}">${I("route")}Открыть в 2ГИС</button>` : ""}</form>`;
}

function roadSheet() {
  const r = state.settings.road;
  const names = [...new Set(lessons().map((l) => l.building).filter(Boolean))].sort((a, b) => a.localeCompare(b, "ru"));
  return `<h2>Дорога</h2><p class="sub">Сколько вы добираетесь — и приложение подскажет, когда выходить. Время до каждого корпуса задаётся во вкладке «Корпуса».</p>
    <div class="seg" style="margin:16px 0">${Object.entries(MODES).map(([k, [label, icon]]) => `<button class="${r.mode === k ? "on" : ""}" data-a="mode" data-v="${k}">${I(icon)}${label}</button>`).join("")}</div>
    <form data-form="road"><div class="two">
      <label class="f"><span>Запас, мин</span><input class="in" name="margin" inputmode="numeric" value="${r.marginMin}"></label>
      <label class="f"><span>Переезд между корпусами</span><input class="in" name="transfer" inputmode="numeric" value="${r.transferMin}"></label></div>
      ${Object.keys(r.pairTransfers || {}).length ? `<div class="rows">${Object.entries(r.pairTransfers).map(([k, v]) => `<div class="row"><div style="flex:1">${esc(k)}</div><b>${v} мин</b><button type="button" data-a="pair-del" data-v="${esc(k)}" aria-label="Удалить">✕</button></div>`).join("")}</div>` : ""}
      ${names.length >= 2 ? `<h3 class="section" style="margin-top:12px">Переезд для пары корпусов</h3><div class="two">
        <label class="f"><span>Откуда</span><select class="in" name="from">${names.map((n) => `<option>${esc(n)}</option>`).join("")}</select></label>
        <label class="f"><span>Куда</span><select class="in" name="to">${names.map((n, i) => `<option ${i === 1 ? "selected" : ""}>${esc(n)}</option>`).join("")}</select></label></div>
        <label class="f"><span>Минут (необязательно)</span><input class="in" name="pairMin" inputmode="numeric"></label>` : ""}
      <button class="btn primary" type="submit">Сохранить</button></form>`;
}

function widgetSheet() {
  return `<h2>Виджет для iPhone</h2><p class="sub">Показывает текущую и следующую пару и когда выходить. Работает через бесплатное приложение Scriptable и обновляется каждые 5–15 минут (так решает iOS).</p>
    <ol class="steps">
      <li>Установите <a href="https://apps.apple.com/app/scriptable/id1405459188"><b>Scriptable</b></a> из App Store.</li>
      <li>Нажмите кнопку ниже — скрипт скопируется.</li>
      <li>Откройте Scriptable → <b>+</b> справа вверху → вставьте (долгое нажатие → Вставить) → назовите <b>izyday</b> → Готово.</li>
      <li>На главном экране: долгое нажатие на пустом месте → <b>+</b> → Scriptable → размер побольше → Добавить.</li>
      <li>Сначала виджет пишет «Choose a script» — так и должно быть. Нажмите на него и держите → <b>Изменить виджет</b> (Edit Widget) → <b>Script</b> → выберите <b>izyday</b>. В пункте <b>When Interacting</b> можно выбрать <b>Open URL</b>, чтобы нажатие открывало izyday.</li></ol>
    <button class="btn primary" data-a="copy-widget">${I("widget")}Скопировать скрипт виджета</button>
    <p class="sub">В скрипт попадают ваша группа, дорога и правки на момент копирования. Изменили правки или дорогу — скопируйте и вставьте скрипт заново.</p>`;
}

// ---------- действия ----------
async function doSync() {
  if (ui.syncing) return;
  ui.syncing = true; ui.error = null; render();
  try { await sync(); } catch (e) { ui.error = navigator.onLine ? e.message : "нет интернета"; }
  ui.syncing = false; render();
}

function openRoute(address) {
  const q = encodeURIComponent("Бишкек, " + address);
  location.href = `https://2gis.kg/bishkek/search/${q}`; // на телефоне с 2ГИС ссылка откроется в приложении
}

/** «Мой город» мэрии — где сейчас автобус. Открытого API нет, поэтому просто открываем их приложение или карту. */
function openBus() {
  const map = "https://e-meria.kg/transport-map";
  location.href = isIOS ? "https://apps.apple.com/kg/app/id1666753278" // если приложение стоит, App Store покажет «Открыть»
    : isAndroid ? `intent://#Intent;package=kg.cdt.townsman;S.browser_fallback_url=${encodeURIComponent(map)};end`
    : map;
}

async function copyWidget() {
  const core = (await (await fetch("core.js")).text()).replace(/^export /gm, "");
  const tpl = await (await fetch("widget.js")).text();
  const cfg = { api: API, site: location.origin + location.pathname, groupId: state.settings.groupId, groupTitle: state.settings.groupTitle, road: state.settings.road,
    buildings: state.buildings, overrides: state.overrides, customs: state.customs, copiedAt: Date.now() };
  const script = tpl.replace("/*CONFIG*/", `const CONFIG = ${JSON.stringify(cfg)};`).replace("/*CORE*/", core);
  try { await navigator.clipboard.writeText(script); toast("Скрипт скопирован — вставьте его в Scriptable"); }
  catch { toast("Не удалось скопировать — разрешите доступ к буферу"); }
}

const actions = {
  tab: (v) => { ui.tab = v; ui.sheet = null; window.scrollTo(0, 0); },
  sync: () => doSync(),
  start: async () => { ui.started = true; ui.error = null; render(); try { await loadMeta(); } catch (e) { ui.error = e.message; } },
  "pick-f": (v) => { ui.picker = { faculty: v }; window.scrollTo(0, 0); },
  "pick-c": (v) => { ui.picker = { ...ui.picker, course: +v }; window.scrollTo(0, 0); },
  "pick-g": (v, el) => { chooseGroup(v, el.dataset.t); ui.picker = null; ui.tab = "today"; doSync(); },
  "pick-back": () => { const p = ui.picker ?? {}; ui.picker = p.course ? { faculty: p.faculty } : p.faculty ? {} : null; if (!ui.picker && !state.settings.groupId) ui.started = false; },
  "change-group": async () => { ui.picker = {}; if (!state.meta) try { await loadMeta(); } catch (e) { ui.error = e.message; } },
  wk: (v) => { ui.weekOffset = v === "0" ? 0 : ui.weekOffset + +v; ui.day = null; },
  day: (v) => { ui.day = v; },
  open: (v) => { ui.sheet = { kind: "lesson", id: v }; },
  edit: (v) => { ui.sheet = { kind: "edit", id: v }; },
  add: (v) => { ui.sheet = { kind: "edit", date: v }; },
  close: () => { ui.sheet = null; },
  route: (v) => openRoute(v),
  bus: () => openBus(),
  keep: (v) => { const l = findLesson(v); state.overrides[l.lessonKey] = keepMine(l.override, l.site); persist("overrides"); },
  reset: (v) => { const l = findLesson(v); delete state.overrides[l.lessonKey]; persist("overrides"); if (l.origin === "orphan") ui.sheet = null; },
  "del-custom": (v) => { state.customs = state.customs.filter((c) => String(c.id) !== v); persist("customs"); ui.sheet = null; },
  bld: (v) => { ui.sheet = { kind: "bld", name: v }; },
  road: () => { ui.sheet = { kind: "road" }; },
  mode: (v) => { state.settings.road = { ...state.settings.road, mode: v }; persist("settings"); },
  "pair-del": (v) => { const p = { ...state.settings.road.pairTransfers }; delete p[v]; state.settings.road = { ...state.settings.road, pairTransfers: p }; persist("settings"); },
  "widget-ios": () => { ui.sheet = { kind: "widget" }; },
  "copy-widget": () => copyWidget(),
};

document.addEventListener("click", async (e) => {
  const el = e.target.closest("[data-a]");
  if (!el) return;
  if (el.tagName === "A") return;
  e.preventDefault();
  await actions[el.dataset.a]?.(el.dataset.v, el);
  render();
});

const opt = (v) => (v.trim() === "" ? null : v.trim());
const TIME = /^([01]\d|2[0-3]):[0-5]\d$/;

document.addEventListener("submit", (e) => {
  e.preventDefault();
  const form = e.target, d = Object.fromEntries(new FormData(form));
  const err = (t) => { form.querySelector("#form-err").textContent = t; };
  const kind = form.dataset.form;
  if (kind === "edit" || kind === "new") {
    if (!TIME.test(d.startTime) || !TIME.test(d.endTime)) return err("Укажите время начала и конца");
    if (d.endTime <= d.startTime) return err("Конец раньше начала");
    const l = form.dataset.v ? findLesson(form.dataset.v) : null;
    if (!l || l.origin === "custom") {
      if (!d.subject?.trim()) return err("Укажите предмет");
      const id = l?.custom?.id ?? Date.now();
      const c = { id, date: d.date, startTime: d.startTime, endTime: d.endTime, subject: d.subject.trim(), lessonType: d.lessonType?.trim() ?? "",
        building: opt(d.building), room: opt(d.room), address: opt(d.address), teacher: opt(d.teacher), note: opt(d.note) };
      state.customs = [...state.customs.filter((x) => x.id !== id), c];
      persist("customs");
    } else {
      // правка хранит только отличия от текущей версии с сайта
      const base = l.site ?? l.override.base;
      const diff = (k, v) => (v === (base[k] ?? null) ? null : v);
      const o = { lessonKey: base.lessonKey, baseHash: base.contentHash, base,
        date: diff("date", d.date), startTime: diff("startTime", d.startTime), endTime: diff("endTime", d.endTime),
        building: diff("building", opt(d.building)), room: diff("room", opt(d.room)), address: opt(d.address), teacher: diff("teacher", opt(d.teacher)),
        cancelled: !!d.cancelled, note: opt(d.note), createdAt: l.override?.createdAt ?? Date.now(), updatedAt: Date.now() };
      const empty = ["date", "startTime", "endTime", "building", "room", "address", "teacher", "note"].every((k) => o[k] == null) && !o.cancelled;
      if (empty) delete state.overrides[base.lessonKey]; else state.overrides[base.lessonKey] = o;
      persist("overrides");
    }
    ui.sheet = null;
  } else if (kind === "bld") {
    const name = form.dataset.v;
    state.buildings[name] = { ...state.buildings[name], address: opt(d.address), travelFromHomeMin: d.travel.trim() ? +d.travel : null, routes: opt(d.routes) };
    persist("buildings");
    ui.sheet = null;
  } else if (kind === "road") {
    const r = { ...state.settings.road, marginMin: +d.margin || 0, transferMin: +d.transfer || 0 };
    if (d.pairMin?.trim() && d.from !== d.to) r.pairTransfers = { ...r.pairTransfers, [transferKey(d.from, d.to)]: +d.pairMin };
    state.settings.road = r;
    persist("settings");
    ui.sheet = null;
  }
  render();
  toast("Сохранено");
});

// раз в 30 секунд — пересчитать «сейчас» (кроме открытых форм, чтобы не сбить ввод)
setInterval(() => { if (!ui.sheet && document.visibilityState === "visible") render(); }, 30e3);
document.addEventListener("visibilitychange", () => {
  if (document.visibilityState === "visible" && state.settings.groupId && Date.now() - state.settings.lastSync > 6 * 3600e3) doSync();
});
if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js");

render();
if (state.settings.groupId && Date.now() - state.settings.lastSync > 6 * 3600e3) doSync();
pingDaily().catch(() => {});
// на первом экране показываем число пользователей — для этого нужен свежий /v1/meta
if (!state.settings.groupId) loadMeta().then(render).catch(() => {});
