// Управление кодами izyday. Запуск из корня проекта:
//   node tools/izy.ts keygen              — ключи подписи и пароль админки (один раз)
//   node tools/izy.ts generate --count 100 — новые коды → codes/codes-<дата>.csv и .html (+ загрузка, если сервер настроен)
//   node tools/izy.ts upload              — загрузить на сервер хэши всех кодов из codes/
//   node tools/izy.ts list                — коды и их статусы на сервере
//   node tools/izy.ts revoke <код>        — отозвать код
//   node tools/izy.ts reset <код>         — отвязать от телефона (смена телефона, срок не меняется)
// Настройки сервера — в tools/.env: IZYDAY_API=https://...  IZYDAY_ADMIN_TOKEN=...
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { generateCode, normalizeCode, hashCode, generateKeyPair } from "../server/src/license.ts";

const ROOT = fileURLToPath(new URL("..", import.meta.url));
const ENV_FILE = join(ROOT, "tools", ".env");
if (existsSync(ENV_FILE)) process.loadEnvFile(ENV_FILE);
// IZYDAY_CODES_DIR — только для тестов, чтобы не смешивать с настоящими кодами
const CODES_DIR = process.env.IZYDAY_CODES_DIR ?? join(ROOT, "codes");
const API = process.env.IZYDAY_API?.replace(/\/+$/, "");
const TOKEN = process.env.IZYDAY_ADMIN_TOKEN;

const CONTACT = "Telegram @errrrmek";

// ---------- файлы с кодами ----------

/** Все открытые коды из codes/*.csv: {код → файл}. */
export function readLocalCodes(dir = CODES_DIR): Map<string, string> {
  const out = new Map<string, string>();
  if (!existsSync(dir)) return out;
  for (const f of readdirSync(dir).filter((n) => n.endsWith(".csv"))) {
    for (const line of readFileSync(join(dir, f), "utf8").split(/\r?\n/).slice(1)) {
      const code = line.split(";")[1];
      if (code) out.set(code, f);
    }
  }
  return out;
}

export function toCsv(codes: string[]): string {
  // «;» и BOM — чтобы Excel на русской Windows открыл без мусора
  return "﻿№;код;статус\n" + codes.map((c, i) => `${i + 1};${c};new`).join("\n") + "\n";
}

export function toHtml(codes: string[], date: string): string {
  const cards = codes.map((c, i) => `<div class="card"><div class="n">№${i + 1}</div><div class="app">izyday</div><div class="code">${c}</div><div class="small">Код активации на 12 месяцев с момента ввода.<br>Работает на одном телефоне.<br>Вопросы: ${CONTACT}</div></div>`).join("\n");
  return `<!doctype html><html lang="ru"><head><meta charset="utf-8"><title>Коды izyday ${date}</title><style>
body{font-family:Arial,sans-serif;margin:10mm}.grid{display:grid;grid-template-columns:repeat(3,1fr);gap:4mm}
.card{border:1px dashed #888;padding:4mm;break-inside:avoid;position:relative}.n{position:absolute;right:3mm;top:2mm;font-size:9pt;color:#888}
.app{font-weight:bold;font-size:12pt}.code{font-family:Consolas,monospace;font-size:16pt;letter-spacing:1px;margin:3mm 0}.small{font-size:8pt;color:#444}
</style></head><body><div class="grid">\n${cards}\n</div></body></html>\n`;
}

// ---------- сервер ----------

async function api(method: string, path: string, body?: unknown) {
  if (!API || !TOKEN) throw new Error("Сервер не настроен: заполните tools/.env (IZYDAY_API и IZYDAY_ADMIN_TOKEN)");
  const res = await fetch(API + path, { method, headers: { Authorization: `Bearer ${TOKEN}`, "Content-Type": "application/json" }, body: body ? JSON.stringify(body) : undefined });
  const data = await res.json().catch(() => null);
  if (!res.ok) throw new Error(`Сервер ответил ${res.status}: ${data?.message ?? ""}`);
  return data;
}

async function upload(codes: string[]) {
  const hashes = await Promise.all(codes.map((c) => hashCode(normalizeCode(c)!)));
  for (let i = 0; i < hashes.length; i += 50) await api("POST", "/v1/admin/codes", { hashes: hashes.slice(i, i + 50) });
  console.log(`Загружено на сервер: ${hashes.length} (повторная загрузка безопасна — дубли пропускаются)`);
}

async function codeHashArg(arg: string | undefined) {
  const n = normalizeCode(arg ?? "");
  if (!n) throw new Error("Укажите код, например: XXXX-XXXX-XXXX");
  return hashCode(n);
}

const fmt = (ms: number | null) => (ms ? new Date(ms + 6 * 3600_000).toISOString().slice(0, 10) : "—");
const STATUS: Record<string, string> = { new: "свободен", activated: "активирован", revoked: "отозван" };

// ---------- команды ----------

async function main(argv: string[]) {
  const [cmd, ...rest] = argv;
  switch (cmd) {
    case "keygen": {
      const keysDir = join(ROOT, "keys");
      if (existsSync(join(keysDir, "private.txt"))) throw new Error("keys/private.txt уже есть. Если перезаписать — все выданные лицензии перестанут работать.");
      mkdirSync(keysDir, { recursive: true });
      const { privateKey, publicKey } = await generateKeyPair();
      const admin = Buffer.from(crypto.getRandomValues(new Uint8Array(24))).toString("base64url");
      writeFileSync(join(keysDir, "private.txt"), privateKey + "\n");
      writeFileSync(join(keysDir, "public.txt"), publicKey + "\n");
      writeFileSync(join(keysDir, "admin-token.txt"), admin + "\n");
      console.log("Готово: keys/private.txt, keys/public.txt, keys/admin-token.txt\nСохраните папку keys в надёжное место (флешка/облако). В git она не попадает.");
      return;
    }
    case "generate": {
      const i = rest.indexOf("--count");
      const count = Number(i >= 0 ? rest[i + 1] : 100);
      if (!Number.isInteger(count) || count < 1 || count > 10000) throw new Error("--count от 1 до 10000");
      const existing = readLocalCodes();
      const codes = new Set<string>();
      while (codes.size < count) { const c = generateCode(); if (!existing.has(c)) codes.add(c); }
      const list = [...codes];
      mkdirSync(CODES_DIR, { recursive: true });
      const stamp = new Date(Date.now() + 6 * 3600_000).toISOString().slice(0, 16).replace("T", "_").replace(":", "-");
      const name = `codes-${stamp}`;
      if (existsSync(join(CODES_DIR, name + ".csv"))) throw new Error(`${name}.csv уже есть, подождите минуту`);
      writeFileSync(join(CODES_DIR, name + ".csv"), toCsv(list));
      writeFileSync(join(CODES_DIR, name + ".html"), toHtml(list, stamp));
      console.log(`Создано ${count} кодов: codes/${name}.csv и codes/${name}.html`);
      if (API && TOKEN) await upload(list);
      else console.log("Сервер ещё не настроен — после деплоя выполните: node tools/izy.ts upload");
      return;
    }
    case "upload":
      return upload([...readLocalCodes().keys()]);
    case "list": {
      const local = new Map<string, string>();
      for (const c of readLocalCodes().keys()) local.set(await hashCode(normalizeCode(c)!), c);
      const rows: any[] = await api("GET", "/v1/admin/codes");
      for (const r of rows) console.log(`${String(r.id).padStart(4)}  ${local.get(r.code_hash) ?? "(нет в codes/)".padEnd(14)}  ${(STATUS[r.status] ?? r.status).padEnd(12)} активирован: ${fmt(r.activated_at)}  до: ${fmt(r.expires_at)}${r.bound ? "" : r.expires_at ? "  (отвязан)" : ""}`);
      const by = (s: string) => rows.filter((r) => r.status === s).length;
      console.log(`Всего ${rows.length}: свободно ${by("new")}, активировано ${by("activated")}, отозвано ${by("revoked")}`);
      return;
    }
    case "revoke":
    case "reset":
      await api("POST", `/v1/admin/codes/${cmd}`, { hash: await codeHashArg(rest[0]) });
      console.log(cmd === "revoke" ? "Код отозван." : "Код отвязан от телефона. Студент может ввести его на новом телефоне, срок прежний.");
      return;
    default:
      console.log(readFileSync(new URL(import.meta.url), "utf8").split("\n").slice(0, 9).join("\n"));
  }
}

if (import.meta.main) {
  main(process.argv.slice(2)).catch((e) => { console.error("Ошибка: " + e.message); process.exit(1); });
}
