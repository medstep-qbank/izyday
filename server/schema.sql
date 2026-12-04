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

-- Коды активации: хранится только SHA-256
CREATE TABLE IF NOT EXISTS codes (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  code_hash TEXT NOT NULL UNIQUE,
  status TEXT NOT NULL DEFAULT 'new',   -- new | activated | revoked
  device_id_hash TEXT,
  activated_at INTEGER,
  expires_at INTEGER,                   -- не сбрасывается при смене телефона
  created_at INTEGER NOT NULL
);

-- Пробный период
CREATE TABLE IF NOT EXISTS trials (
  device_id_hash TEXT PRIMARY KEY,
  first_seen INTEGER NOT NULL
);

-- Попытки активации для ограничения частоты
CREATE TABLE IF NOT EXISTS attempts (
  key TEXT NOT NULL,
  ts INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS attempts_key_ts ON attempts (key, ts);
