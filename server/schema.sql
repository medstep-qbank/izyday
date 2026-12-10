-- Схема D1. Запуск: npm run db:local (локально) / npm run db:remote (на Cloudflare)

-- Разные значения: список групп с сайта ('groups'), настройки ('settings')
CREATE TABLE IF NOT EXISTS kv (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

-- Расписание одной группы на одну неделю
CREATE TABLE IF NOT EXISTS schedules (
  group_id TEXT NOT NULL,
  week TEXT NOT NULL,            -- 2026-W49
  lessons TEXT NOT NULL,         -- JSON-массив Lesson
  message TEXT,                  -- «На эту неделю занятия не поставлены»
  content_hash TEXT NOT NULL,
  fetched_at INTEGER NOT NULL,   -- последняя УДАЧНАЯ загрузка
  checked_at INTEGER NOT NULL,   -- последняя попытка (удачная или нет)
  error TEXT,                    -- ошибка последней попытки
  PRIMARY KEY (group_id, week)
);

-- Группы, у которых есть пользователи: только их обновляет cron
CREATE TABLE IF NOT EXISTS tracked_groups (
  group_id TEXT PRIMARY KEY,
  last_seen_at INTEGER NOT NULL
);

-- Справочник корпусов: адреса заполняет владелец
CREATE TABLE IF NOT EXISTS buildings (
  name TEXT PRIMARY KEY,
  address TEXT
);

-- Анонимный счётчик: случайный номер установки, без личных данных
CREATE TABLE IF NOT EXISTS installs (
  id TEXT PRIMARY KEY,          -- случайный номер, придуманный приложением
  platform TEXT NOT NULL,       -- android | web
  ip_day TEXT NOT NULL,         -- отпечаток «адрес + день» только для защиты от накрутки; адрес не хранится
  first_seen INTEGER NOT NULL,
  last_seen INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS installs_last_seen ON installs (last_seen);
CREATE INDEX IF NOT EXISTS installs_ip_day ON installs (ip_day);
