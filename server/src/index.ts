import { parseGroups, parseSchedule, sha256, type Faculty } from "./parser.ts";
import { mondayOf, isoWeek, weekToMonday, addDays } from "./time.ts";
import { normalizeCode, hashCode, signToken } from "./license.ts";

interface Env {
  DB: D1Database;
  ADMIN_TOKEN: string;
  SIGNING_KEY: string; // Ed25519 PKCS8 base64
  SOURCE_BASE: string;
  USER_AGENT: string;
}

const DAY = 86400_000;
const TRIAL_MS = 3 * DAY;
const LICENSE_MS = 365 * DAY;
const GROUPS_TTL = DAY;
const TRACK_DAYS = 30;     // группа «активна», если её запрашивали за последние 30 дней
const BATCH = 20;          // загрузок за один запуск cron (лимит бесплатного тарифа — 50 внешних запросов)
const REFRESH_AGE = 6 * 3600_000;
const PAUSE_MS = 2000;     // пауза между запросами к сайту академии
const ATTEMPTS_PER_HOUR = 5;

// Значения по умолчанию; меняются через PUT /v1/admin/settings без пересборки приложения
const DEFAULT_SETTINGS = {
  price: 500,
  currency: "сом",
  period: "12 месяцев",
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

const DEVICE_RE = /^[0-9a-f]{64}$/; // приложение шлёт SHA-256(соль + ANDROID_ID), не сам ID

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

async function meta(env: Env) {
  const [faculties, settings, buildings] = await Promise.all([
    getGroups(env),
    kvGet<Partial<typeof DEFAULT_SETTINGS>>(env, "settings"),
    env.DB.prepare("SELECT name, address FROM buildings ORDER BY name").all(),
  ]);
  return json({ ...DEFAULT_SETTINGS, ...settings?.value, faculties, buildings: buildings.results, serverTime: Date.now() });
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

/** Лимит: не больше 5 попыток в час с одного deviceId и с одного IP. */
async function rateLimited(env: Env, keys: string[]): Promise<boolean> {
  const since = Date.now() - 3600_000;
  for (const k of keys) {
    const r = await env.DB.prepare("SELECT COUNT(*) AS n FROM attempts WHERE key = ? AND ts > ?").bind(k, since).first<{ n: number }>();
    if ((r?.n ?? 0) >= ATTEMPTS_PER_HOUR) return true;
  }
  await env.DB.batch(keys.map((k) => env.DB.prepare("INSERT INTO attempts (key, ts) VALUES (?, ?)").bind(k, Date.now())));
  return false;
}

const licenseToken = (env: Env, deviceIdHash: string, codeId: number, expiresAt: number) =>
  signToken({ type: "license", deviceIdHash, codeId, issuedAt: Date.now(), expiresAt }, env.SIGNING_KEY);

/** Пробный период. Если на устройстве уже активирован действующий код (переустановка) — сразу отдаём лицензию. */
async function trial(req: Request, env: Env) {
  const { deviceId } = await body(req);
  if (!DEVICE_RE.test(deviceId ?? "")) return fail(400, "bad_device", "Некорректный идентификатор устройства");
  const now = Date.now();

  const lic = await env.DB.prepare("SELECT id, expires_at FROM codes WHERE device_id_hash = ? AND status = 'activated' AND expires_at > ? ORDER BY expires_at DESC")
    .bind(deviceId, now).first<{ id: number; expires_at: number }>();
  if (lic) return json({ token: await licenseToken(env, deviceId, lic.id, lic.expires_at) });

  await env.DB.prepare("INSERT OR IGNORE INTO trials (device_id_hash, first_seen) VALUES (?, ?)").bind(deviceId, now).run();
  const t = await env.DB.prepare("SELECT first_seen FROM trials WHERE device_id_hash = ?").bind(deviceId).first<{ first_seen: number }>();
  const token = await signToken({ type: "trial", deviceIdHash: deviceId, issuedAt: now, expiresAt: t!.first_seen + TRIAL_MS }, env.SIGNING_KEY);
  return json({ token });
}

async function activate(req: Request, env: Env) {
  const { code, deviceId } = await body(req);
  if (!DEVICE_RE.test(deviceId ?? "")) return fail(400, "bad_device", "Некорректный идентификатор устройства");
  const ip = req.headers.get("CF-Connecting-IP") ?? "local";
  if (await rateLimited(env, ["dev:" + deviceId, "ip:" + ip])) return fail(429, "too_many", "Слишком много попыток. Попробуйте через час");

  const normalized = normalizeCode(code ?? "");
  if (!normalized) return fail(400, "bad_code", "Неверный код");
  const row = await env.DB.prepare("SELECT * FROM codes WHERE code_hash = ?").bind(await hashCode(normalized)).first<any>();
  if (!row) return fail(404, "bad_code", "Неверный код");
  if (row.status === "revoked") return fail(403, "revoked", "Код отозван");

  const now = Date.now();
  if (row.expires_at && row.expires_at <= now) return fail(403, "expired", "Срок действия кода закончился");
  if (row.status === "activated" && row.device_id_hash !== deviceId) return fail(409, "code_used", "Код уже использован на другом телефоне");

  // Новый код — срок 365 дней от сегодня. После сброса (смена телефона) expires_at сохраняется — срок не продлевается.
  const expiresAt = row.expires_at ?? now + LICENSE_MS;
  await env.DB.prepare("UPDATE codes SET status = 'activated', device_id_hash = ?2, activated_at = COALESCE(activated_at, ?3), expires_at = ?4 WHERE id = ?1")
    .bind(row.id, deviceId, now, expiresAt).run();
  return json({ token: await licenseToken(env, deviceId, row.id, expiresAt) });
}

// ---------- админка ----------

async function admin(req: Request, env: Env, path: string) {
  const auth = req.headers.get("Authorization") ?? "";
  if (!env.ADMIN_TOKEN || env.ADMIN_TOKEN.length < 16 || auth !== `Bearer ${env.ADMIN_TOKEN}`) return fail(401, "unauthorized", "Нет доступа");

  if (req.method === "GET" && path === "/v1/admin/codes") {
    const r = await env.DB.prepare("SELECT id, code_hash, status, device_id_hash IS NOT NULL AS bound, activated_at, expires_at, created_at FROM codes ORDER BY id").all();
    return json(r.results);
  }
  const b = await body(req);
  if (req.method === "POST" && path === "/v1/admin/codes") {
    // CLI присылает только хэши: открытые коды на сервер не попадают
    const hashes: string[] = Array.isArray(b.hashes) ? b.hashes : [];
    if (!hashes.length || hashes.some((h) => !/^[0-9a-f]{64}$/.test(h))) return fail(400, "bad_hashes", "Нужен массив SHA-256");
    const now = Date.now();
    await env.DB.batch(hashes.map((h) => env.DB.prepare("INSERT OR IGNORE INTO codes (code_hash, created_at) VALUES (?, ?)").bind(h, now)));
    return json({ added: hashes.length });
  }
  if (req.method === "POST" && (path === "/v1/admin/codes/revoke" || path === "/v1/admin/codes/reset")) {
    const sql = path.endsWith("revoke")
      ? "UPDATE codes SET status = 'revoked' WHERE code_hash = ?"
      // Смена телефона: отвязать устройство, срок оставить прежним
      : "UPDATE codes SET status = CASE WHEN status = 'activated' THEN 'new' ELSE status END, device_id_hash = NULL WHERE code_hash = ?";
    const r = await env.DB.prepare(sql).bind(b.hash ?? "").run();
    return r.meta.changes ? json({ ok: true }) : fail(404, "not_found", "Код не найден");
  }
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
  await env.DB.prepare("DELETE FROM attempts WHERE ts < ?").bind(now - 3600_000).run();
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
      if (req.method === "POST" && path === "/v1/trial") return await trial(req, env);
      if (req.method === "POST" && path === "/v1/activate") return await activate(req, env);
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
