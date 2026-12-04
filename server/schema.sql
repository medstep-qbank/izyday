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
