# izyday

Бесплатное Android-приложение с расписанием КГМА: виджет «что сейчас / что дальше / когда выходить», ручные правки поверх расписания с сайта, работа без интернета.

| Папка | Что внутри |
|---|---|
| `server/` | Cloudflare Worker + D1: забирает расписание с kgma.kg и отдаёт приложению (`/v1/meta`, `/v1/schedule`) |
| `android/` | приложение: Kotlin, Jetpack Compose, Room, WorkManager, Glance-виджет |
| `web/` | веб-версия для iPhone (PWA) и виджет через Scriptable — https://izyday.izyexam-site.workers.dev |
| `tools/` | `izy.ts` — объявления и адреса корпусов на сервере |
| `docs/` | [для владельца](docs/для-владельца.md) · [для студента](docs/для-студента.md) · [как устроен сайт КГМА](docs/source.md) |
| `.github/workflows/` | тесты, выпуск APK по тегу `v*`, деплой сервера |

Выпуск новой версии: `git tag v1.0.1 && git push origin v1.0.1` — GitHub соберёт подписанный APK и выложит его в Releases.

Тесты: `cd server && node --test "test/**/*.test.ts"`, `cd web && node --test "test/*.test.js"` и `cd android && ./gradlew testDebugUnitTest`.
