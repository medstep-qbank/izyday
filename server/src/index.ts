import { parseGroups, parseSchedule, sha256, type Faculty } from "./parser.ts";
import { mondayOf, isoWeek, weekToMonday, addDays } from "./time.ts";

interface Env {
  DB: D1Database;
  ADMIN_TOKEN: string;
  SOURCE_BASE: string;
  USER_AGENT: string;
}

const DAY = 86400_000;
const GROUPS_TTL = DAY;
const TRACK_DAYS = 30;     // группа «активна», если её запрашивали за последние 30 дней
const BATCH = 20;          // загрузок за один запуск cron (лимит бесплатного тарифа — 50 внешних запросов)
const REFRESH_AGE = 6 * 3600_000;
const PAUSE_MS = 2000;     // пауза между запросами к сайту академии

// Значения по умолчанию; меняются через PUT /v1/admin/settings без пересборки приложения
const DEFAULT_SETTINGS = {
  contactTelegram: "errrrmek",
  minVersion: 1,
  latestVersion: 1,
  apkUrl: "",
  announcement: "",
};

// ---------- утилиты ----------

const CORS = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "Content-Type, If-None-Match, Authorization", "Access-Control-Expose-Headers": "ETag" };

function json(data: unknown, status = 200, headers: Record<string, string> = {}) {
  return new Response(JSON.stringify(data), { status, headers: { "Content-Type": "application/json; charset=utf-8", ...CORS, ...headers } });
}
const fail = (status: number, error: string, message: string) => json({ error, message }, status);

async function body(req: Request): Promise<any> {
  try { return await req.json(); } catch { return {}; }
}

async function kvGet<T>(env: Env, key: string): Promise<{ value: T; updatedAt: number } | null> {
  const r = await env.DB.prepare("SELECT value, updated_at FROM kv WHERE key = ?").bind(key).first<{ value: string; updated_at: number }>();
  return r ? { value: JSON.parse(r.value), updatedAt: r.updated_at } : null;
}
async function kvPut(env: Env, key: string, value: unknown) {
  await env.DB.prepare("INSERT INTO kv (key, value, updated_at) VALUES (?1, ?2, ?3) ON CONFLICT(key) DO UPDATE SET value = ?2, updated_at = ?3")
    .bind(key, JSON.stringify(value), Date.now()).run();
}

async function fetchSource(env: Env, path: string): Promise<string> {
  const res = await fetch(env.SOURCE_BASE + path, {
    headers: { "User-Agent": env.USER_AGENT, Accept: "application/json" },
    signal: AbortSignal.timeout(15000),
  });
  if (!res.ok) throw new Error(`HTTP ${res.status} ${path}`);
  return res.text();
}

// ---------- данные сайта ----------

async function refreshGroups(env: Env): Promise<Faculty[]> {
  const faculties = parseGroups(await fetchSource(env, "/ru/json/schedule/groups/get"));
  await kvPut(env, "groups", faculties);
  return faculties;
}

/** Список групп из БД; если его нет — скачать. Если сайт лежит, отдаём старый. */
async function getGroups(env: Env): Promise<Faculty[]> {
  const cached = await kvGet<Faculty[]>(env, "groups");
  if (cached) return cached.value;
  return refreshGroups(env);
}

function groupExists(faculties: Faculty[], id: string) {
  return faculties.some((f) => f.courses.some((c) => c.groups.some((g) => g.id === id)));
}

/** Скачать и сохранить неделю. При ошибке старые данные не трогаем, только отмечаем попытку. */
async function fetchWeek(env: Env, groupId: string, week: string): Promise<void> {
  const monday = weekToMonday(week)!;
  const now = Date.now();
  try {
    const text = await fetchSource(env, `/ru/json/schedule/${encodeURIComponent(groupId)}/${monday}/get`);
    const r = await parseSchedule(text, groupId);
    const lessons = r.kind === "ok" ? r.lessons : [];
    const message = r.kind === "empty" ? r.message : null;
    const hash = (await sha256(JSON.stringify({ lessons, message }))).slice(0, 16);
    await env.DB.prepare(
      `INSERT INTO schedules (group_id, week, lessons, message, content_hash, fetched_at, checked_at, error)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?6, NULL)
       ON CONFLICT(group_id, week) DO UPDATE SET lessons = ?3, message = ?4, content_hash = ?5, fetched_at = ?6, checked_at = ?6, error = NULL`,
    ).bind(groupId, week, JSON.stringify(lessons), message, hash, now).run();
  } catch (e) {
    const err = String((e as Error).message ?? e).slice(0, 500);
    console.error("fetchWeek", groupId, week, err);
    // если строки ещё нет — ничего не создаём, чтобы не выдать пустое расписание за настоящее
    await env.DB.prepare("UPDATE schedules SET checked_at = ?3, error = ?4 WHERE group_id = ?1 AND week = ?2")
      .bind(groupId, week, now, err).run();
    throw e;
  }
}

// ---------- публичное API ----------

/** Сколько установок отмечались за сутки, неделю, месяц. */
async function activeUsers(env: Env) {
  const now = Date.now();
  const r = await env.DB.prepare(
    "SELECT SUM(last_seen > ?1) AS day, SUM(last_seen > ?2) AS week, COUNT(*) AS month FROM installs WHERE last_seen > ?3",
  ).bind(now - DAY, now - 7 * DAY, now - 30 * DAY).first<{ day: number | null; week: number | null; month: number }>();
  return { day: r?.day ?? 0, week: r?.week ?? 0, month: r?.month ?? 0 };
}

const INSTALL_RE = /^[a-z0-9-]{16,64}$/;
const NEW_INSTALLS_PER_IP_DAY = 5;

/** Анонимная отметка «приложение живо»: только случайный номер установки и платформа. */
async function ping(req: Request, env: Env) {
  const { id, platform } = await body(req);
  if (!INSTALL_RE.test(id ?? "") || !["android", "web"].includes(platform)) return fail(400, "bad_ping", "Некорректная отметка");
  const now = Date.now();
  const r = await env.DB.prepare("UPDATE installs SET last_seen = ?2 WHERE id = ?1").bind(id, now).run();
  if (r.meta.changes) return json({ ok: true });
  // от накрутки: не больше 5 новых установок в день с одного адреса; храним не адрес, а его отпечаток за этот день
  const ipDay = (await sha256(new Date(now).toISOString().slice(0, 10) + "|" + (req.headers.get("CF-Connecting-IP") ?? "local"))).slice(0, 16);
  const n = await env.DB.prepare("SELECT COUNT(*) AS n FROM installs WHERE ip_day = ?").bind(ipDay).first<{ n: number }>();
  if ((n?.n ?? 0) >= NEW_INSTALLS_PER_IP_DAY) return json({ ok: true, counted: false });
  await env.DB.prepare("INSERT OR IGNORE INTO installs (id, platform, ip_day, first_seen, last_seen) VALUES (?1, ?2, ?3, ?4, ?4)")
    .bind(id, platform, ipDay, now).run();
  return json({ ok: true });
}

async function meta(env: Env) {
  const [faculties, settings, buildings] = await Promise.all([
    getGroups(env),
    kvGet<Partial<typeof DEFAULT_SETTINGS>>(env, "settings"),
    env.DB.prepare("SELECT name, address FROM buildings ORDER BY name").all(),
  ]);
  // только известные настройки: старые ключи в базе (например, цена) наружу не уходят
  const known = Object.fromEntries(Object.keys(DEFAULT_SETTINGS).filter((k) => settings?.value && k in settings.value).map((k) => [k, (settings!.value as any)[k]]));
  return json({ ...DEFAULT_SETTINGS, ...known, faculties, buildings: buildings.results, users: await activeUsers(env), serverTime: Date.now() });
}

async function schedule(req: Request, env: Env, url: URL) {
  const groupId = url.searchParams.get("group") ?? "";
  const week = url.searchParams.get("week") ?? "";
  if (!weekToMonday(week)) return fail(400, "bad_week", "Неделя должна быть в формате 2026-W49");
  if (!groupExists(await getGroups(env), groupId)) return fail(404, "no_group", "Такой группы нет");

  const now = Date.now();
  await env.DB.prepare("INSERT INTO tracked_groups (group_id, last_seen_at) VALUES (?1, ?2) ON CONFLICT(group_id) DO UPDATE SET last_seen_at = ?2")
    .bind(groupId, now).run();

  const read = () => env.DB.prepare("SELECT * FROM schedules WHERE group_id = ? AND week = ?").bind(groupId, week).first<any>();
  let row = await read();
  if (!row) {
    // Первая загрузка «по требованию» — только для близких недель, чтобы нельзя было заставить нас обойти весь сайт
    const cur = isoWeek(mondayOf(now));
    const allowed = [isoWeek(addDays(mondayOf(now), -7)), cur, isoWeek(addDays(mondayOf(now), 7))];
    if (!allowed.includes(week)) return fail(404, "no_data", "Нет данных на эту неделю");
    try { await fetchWeek(env, groupId, week); } catch { return fail(503, "source_down", "Сайт академии сейчас недоступен, попробуйте позже"); }
    row = await read();
  }

  const etag = `"${row.content_hash}"`;
  if (req.headers.get("If-None-Match") === etag) return new Response(null, { status: 304, headers: { ETag: etag, ...CORS } });
  return json({
    groupId, week, monday: weekToMonday(week),
    lessons: JSON.parse(row.lessons),
    message: row.message,
    contentHash: row.content_hash,
    fetchedAt: row.fetched_at,
    lastError: row.error,
  }, 200, { ETag: etag });
}

// ---------- админка ----------

async function admin(req: Request, env: Env, path: string) {
  const auth = req.headers.get("Authorization") ?? "";
  if (!env.ADMIN_TOKEN || env.ADMIN_TOKEN.length < 16 || auth !== `Bearer ${env.ADMIN_TOKEN}`) return fail(401, "unauthorized", "Нет доступа");

  const b = await body(req);
  if (req.method === "PUT" && path === "/v1/admin/settings") {
    const cur = (await kvGet<object>(env, "settings"))?.value ?? {};
    const next = { ...cur };
    for (const k of Object.keys(DEFAULT_SETTINGS)) if (k in b) (next as any)[k] = b[k];
    await kvPut(env, "settings", next);
    return json({ ...DEFAULT_SETTINGS, ...next });
  }
  if (req.method === "PUT" && path === "/v1/admin/buildings") {
    const list: { name: string; address?: string }[] = Array.isArray(b) ? b : [];
    if (!list.length || list.some((x) => typeof x?.name !== "string")) return fail(400, "bad_buildings", "Нужен массив {name, address}");
    await env.DB.batch(list.map((x) => env.DB.prepare("INSERT INTO buildings (name, address) VALUES (?1, ?2) ON CONFLICT(name) DO UPDATE SET address = ?2").bind(x.name, x.address ?? null)));
    return json({ saved: list.length });
  }
  return fail(404, "not_found", "Нет такого адреса");
}

// ---------- cron ----------

/** Каждый запуск обновляет порцию: активные группы × (текущая, следующая неделя), самые давние первыми. */
async function scheduled(env: Env) {
  const now = Date.now();
  const groups = await kvGet<Faculty[]>(env, "groups");
  if (!groups || now - groups.updatedAt > GROUPS_TTL) {
    try { await refreshGroups(env); } catch (e) { console.error("refreshGroups", e); }
  }

  const cur = isoWeek(mondayOf(now));
  const next = isoWeek(addDays(mondayOf(now), 7));
  const jobs = await env.DB.prepare(
    `SELECT t.group_id, w.week FROM tracked_groups t
     CROSS JOIN (SELECT ?1 AS week UNION ALL SELECT ?2) w
     LEFT JOIN schedules s ON s.group_id = t.group_id AND s.week = w.week
     WHERE t.last_seen_at > ?3 AND (s.checked_at IS NULL OR s.checked_at < ?4)
     ORDER BY COALESCE(s.checked_at, 0) LIMIT ?5`,
  ).bind(cur, next, now - TRACK_DAYS * DAY, now - REFRESH_AGE, BATCH).all<{ group_id: string; week: string }>();

  for (const [i, j] of jobs.results.entries()) {
    if (i > 0) await new Promise((r) => setTimeout(r, PAUSE_MS));
    try { await fetchWeek(env, j.group_id, j.week); } catch { /* уже залогировано, идём дальше */ }
  }
  console.log(`cron: обработано ${jobs.results.length}`);
}

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    const url = new URL(req.url);
    const path = url.pathname.replace(/\/+$/, "");
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: { ...CORS, "Access-Control-Allow-Methods": "GET, POST, PUT, OPTIONS" } });
    try {
      if (req.method === "GET" && path === "/v1/meta") return await meta(env);
      if (req.method === "GET" && path === "/v1/schedule") return await schedule(req, env, url);
      if (req.method === "POST" && path === "/v1/ping") return await ping(req, env);
      if (path.startsWith("/v1/admin/")) return await admin(req, env, path);
      return fail(404, "not_found", "Нет такого адреса");
    } catch (e) {
      console.error(path, e);
      return fail(500, "server_error", "Ошибка сервера");
    }
  },
  async scheduled(_event: ScheduledEvent, env: Env, ctx: ExecutionContext) {
    ctx.waitUntil(scheduled(env));
  },
};
