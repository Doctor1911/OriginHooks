# Координация команды OriginHooks

Документ описывает, как несколько человек и их ИИ-агенты работают над проектом без конфликтов. Официальные правила команды — в [CONTRIBUTING.md](../CONTRIBUTING.md) (вьетнамский, утверждён Doctor). Короткая версия для помощников — в [CONTRIBUTING.md](../CONTRIBUTING.md), правила для ИИ — в [AGENTS.md](../AGENTS.md).

> 🇻🇳 **Bản tiếng Việt cho người mới:** [BAT_DAU_NHANH.md](BAT_DAU_NHANH.md). **Hướng dẫn cho AI:** [AI_WORKFLOW_VI.md](AI_WORKFLOW_VI.md). Thành viên có thể viết Issue/PR bằng tiếng Việt; AI trả lời bằng tiếng Việt khi được yêu cầu.

## 1. Репозиторий и ветки

- **Единственный центральный репозиторий:** `https://github.com/Doctor1911/OriginHooks`
  - Все Issues, обсуждения и Pull Request идут туда. Не develops изолированно в личных форках.
  - Личный форк используется только для push ветки; готовый PR всё равно открывается в `Doctor1911/OriginHooks:dev`.
- **Ветки в центральном репозитории:**
  - `main` — стабильные релизы. Прямые пуши запрещены; только Maintainer мержит `dev` → `main` при выпуске.
  - `dev` — интеграционная ветка, **принимает все PR команды**.
- Временные ветки участников: `feat/<название>`, `fix/<название>`, `chore/<название>` — всегда от свежего `dev` центрального репозитория.

Схема:

```
участник: Issue (ai-ready) → комментарий «беру» → fork (если нет прав) → ветка от dev
                                                      ↓
                              AI пишет код + сборка/тест → Pull Request (base: dev)
                                                      ↓
                        CI (detekt, compileDebugKotlin, assembleDebug, snapshot, Debug APK)
                                                      ↓
                        тестировщики OS 5/6/7 скачивают CI APK, пишут отчёт в PR
                                                      ↓
                                  Maintainer ревьюит и мержит в dev
                                                      ↓
                          при выпуске: версия/бейджи/README → merge dev → main → тег v*
                                                      ↓
                     GitHub Actions: Release APK + .sha256 + GitHub Release + sync LSPosed repo
```

## 2. Роли

| Роль | Кто | Ответственность |
|---|---|---|
| Maintainer / главный | Doctor | Админ репозитория, приём PR в `dev`, финальное ревью, выпуск (`dev` → `main`, versionCode/versionName, бейджи NEW/FIX, тег `v*`, Release) |
| Контрибьюторы / ИИ-разработчики | Vaccinator424 + участники чата + их ИИ | Берут Issue с `ai-ready`, делают ветку/PR в `dev`, прикладывают отчёт о сборке и тестах |
| Тестировщики | участники чата с устройствами OS 5/6/7 | Скачивают APK из Releases или CI Artifacts, проверяют функцию по плану Issue, пишут отчёт в PR/Issue |

## 3. Жизненный цикл задачи

1. **Идея / Баг** → Issue по шаблону в `Doctor1911/OriginHooks/issues`.
2. **Подготовка** → Maintainer проверяет описание, ставит метки (`ai-ready`, `os5`/`os6`/`os7`, `experimental` и т.п.).
3. **В работе** → участник пишет комментарий «Беру в работу»; ставится `in-progress`; создаётся ветка от `dev` и Pull Request (можно Draft).
4. **Готово к тесту** → PR заполнен, сборка проходит; ставится `needs-testing`. Тестировщики пишут отчёт по шаблону из `CONTRIBUTING.md` / `docs/AI_WORKFLOW_VI.md`.
5. **Ревью** → Maintainer смотрит PR, при необходимости просит правки; ставится `needs-review`.
6. **Merged в `dev`** → Issue закрывается через `Closes #N` (или остаётся до релиза — по решению Maintainer).
7. **Релиз** → Maintainer сливает `dev` → `main`, поднимает версию и публикует релиз.

## 4. Pull Request: требования

- База PR — **`dev`** репозитория `Doctor1911/OriginHooks`.
- Один PR = одна Issue/одна фича. Не смешивать несколько несвязанных изменений и рефакторинг.
- В описании: `Closes #N`, что изменено, список файлов, таблица проверки OS 5/6/7, риски, результаты сборки/теста, скриншоты/видео для UI.
- Заполнен шаблон `.github/PULL_REQUEST_TEMPLATE.md`.
- **Не менять `versionCode`/`versionName`**, не трогать `FeatureBadge.NEW/FIX`, не создавать теги/релизы.
- Не коммить APK, `build/`, временные файлы, логи, ключи.
- Не трогать `LICENSE`, `NOTICE`, `upstream/OriginHooks-3.6.0/**`, чужие фичи и строки.
- Соблюдать 5 горячих файлов (`OriginHooksModule.kt`, `FeatureRegistry.kt`, `HookPreferences.kt`, `AppStrings.kt`, `MiuixShell.kt`) — только минимальные добавления.
- Каждый новый/изменённый хук обязан поддерживать LSPosed Hot Reload (`cleanupForHotReload()`, `onRemotePrefsChanged()`), см. `CONTRIBUTING.md` § 3.4.

## 5. Метки (Labels)

Создаются в `Doctor1911/OriginHooks`:

- **Тип**: `bug`, `enhancement`, `documentation`, `question` (стандартные GitHub).
- **ОС**: `os5`, `os6`, `os7`.
- **Процесс**: `ai-ready`, `in-progress`, `needs-testing`, `needs-review`, `blocked`.
- **Область**: `fork-only`, `upstream-ready`, `experimental`.

## 6. Проверка перед PR

1. `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug --console=plain` — 0 ошибок.
2. `python3 scripts/check_pr.py` — проверка гигиены PR.
3. Установить APK поверх (`pm install -r`) минимум 2 раза подряд — проверить Hot Reload.
4. В `/data/adb/lspd/log/modules_*.log` — 0 exception / ClassCastException / crash.
5. Полный цикл: включить → настроить → выключить (чистое возвращение к stock).
6. CI на PR: Detekt, UI snapshot, Debug APK в артефактах — тестировщики других версий OS скачивают и проверяют.

## 7. Релиз (только Maintainer)

1. Убедиться, что `dev` собран, CI зелёный и проверен на устройствах.
2. Обновить `FeatureBadge.NEW/FIX`, README при необходимости.
3. Поднять `versionCode` и `versionName` в `app/build.gradle.kts`.
4. Обновить release notes / «Что нового».
5. Слить `dev` → `main`.
6. Поставить тег `v*` на `main` → GitHub Actions соберёт и подпишет Release APK + `.sha256`, опубликует GitHub Release и синхронизирует LSPosed Module Repo.
7. Убедиться, что APK и исходники приложены; закрыть релизные Issues.

**Запрещено:** пуш в `main`; `rm -rf`/`rm -fr`/`rm -r -f` с root; разрушительные операции с разделами/загрузчиком/OTA; правка `LICENSE`, `NOTICE`, `upstream/OriginHooks-3.6.0/**`.

## 8. Коммуникация

- **GitHub Issues/PR** — единственный источник правды о задачах и решениях.
- **Чат** — быстрые вопросы, анонсы, ссылки на Issue/PR.
- Рабочие языки: вьетнамский, русский, английский; ИИ отвечает на языке участника.
- Архитектурные решения — в [DECISIONS.md](DECISIONS.md); матрица поддержки ОС — в [COMPATIBILITY.md](COMPATIBILITY.md).
