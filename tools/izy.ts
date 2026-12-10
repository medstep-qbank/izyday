// Управление сервером izyday. Запуск из корня проекта:
//   node tools/izy.ts announce "Текст объявления"   — показать объявление всем (пустая строка — убрать)
//   node tools/izy.ts buildings tools/buildings.json — загрузить адреса корпусов
//   node tools/izy.ts status                          — что сейчас отдаёт сервер
// Настройки — в tools/.env:  IZYDAY_API=https://...   IZYDAY_ADMIN_TOKEN=...
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = fileURLToPath(new URL("..", import.meta.url));
const ENV_FILE = join(ROOT, "tools", ".env");
if (existsSync(ENV_FILE)) process.loadEnvFile(ENV_FILE);
const API = process.env.IZYDAY_API?.replace(/\/+$/, "");
const TOKEN = process.env.IZYDAY_ADMIN_TOKEN;

async function api(method: string, path: string, body?: unknown) {
  if (!API) throw new Error("Сервер не настроен: заполните tools/.env (IZYDAY_API и IZYDAY_ADMIN_TOKEN)");
  const res = await fetch(API + path, {
    method,
    headers: { "Content-Type": "application/json", ...(TOKEN ? { Authorization: `Bearer ${TOKEN}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const data = await res.json().catch(() => null);
  if (!res.ok) throw new Error(`Сервер ответил ${res.status}: ${data?.message ?? ""}`);
  return data;
}

async function main([cmd, arg]: string[]) {
  switch (cmd) {
    case "announce":
      await api("PUT", "/v1/admin/settings", { announcement: arg ?? "" });
      console.log(arg ? "Объявление опубликовано." : "Объявление убрано.");
      return;
    case "buildings": {
      if (!arg || !existsSync(arg)) throw new Error("Укажите файл, например: tools/buildings.json");
      const list = JSON.parse(readFileSync(arg, "utf8"));
      const r = await api("PUT", "/v1/admin/buildings", list);
      console.log(`Сохранено адресов: ${r.saved}`);
      return;
    }
    case "status": {
      const m = await api("GET", "/v1/meta");
      console.log(`Версия приложения: ${m.latestVersion} (минимальная ${m.minVersion})`);
      console.log(`Ссылка на APK: ${m.apkUrl || "—"}`);
      console.log(`Объявление: ${m.announcement || "—"}`);
      console.log(`Корпусов с адресами: ${m.buildings.filter((b: any) => b.address).length}`);
      console.log(`Пользователей (приложение + сайт): за сутки ${m.users.day}, за неделю ${m.users.week}, за месяц ${m.users.month}`);
      return;
    }
    default:
      console.log(readFileSync(new URL(import.meta.url), "utf8").split("\n").slice(0, 6).join("\n"));
  }
}

if (import.meta.main) main(process.argv.slice(2)).catch((e) => { console.error("Ошибка: " + e.message); process.exit(1); });
