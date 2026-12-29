# Матрица совместимости OriginHooks

Статус поддержки функций на разных версиях OriginOS. Матрица **живая**: любой PR, который меняет поддержку ОС или добавляет функцию, должен обновить соответствующую строку.

## Обозначения

| Знак | Значение |
|---|---|
| ✅ | Работает, подтверждено тестом на устройстве |
| 🧪 | Код есть, требует проверки / экспериментальная поддержка (особенно OS 6/7) |
| 🚧 | Известная проблема или незавершённая работа (WIP), требуется исправление/тест |
| ⛔ | Не поддерживается на этой ОС; хуки должны безопасно пропускаться |
| ❔ | Не проверено в текущем цикле (не значит «сломано») |

## Базовая точка

- **Официальный релиз upstream**: `v3.6.0` (build 80), ветка `main` репозитория `Doctor1911/OriginHooks`.
- **Предыдущий релиз форка**: `v3.6.1.8 Fork` (build 227) — данные тестов ниже собраны на нём.
- **Тестовое устройство**: iQOO Neo 10 (V2425A), OriginOS 5 / Android 15 (SDK 35).
- **OriginOS 5 / 6**: обязательная поддержка; **OriginOS 7**: поддержка параллельно/экспериментально, пока не подтверждена тестами на реальных устройствах.
- Подробности по версиям ОС: OS 5 = Android 15 (SDK 35), OS 6 = Android 16 (SDK 36), OS 7 = Android 17 (SDK 37).

## Ключевые функции и проблемные зоны

Статус указан по данным тестов на сборке форка build 227; в официальном `dev` состояние может отличаться — обновляйте матрицу по результатам PR и CI.

| Feature ID | Название | OS 5 | OS 6 | OS 7 | Scope | Статус / заметки |
|---|---|---|---|---|---|---|
| `atom_workbench` | Origin Workbench (рабочая область) | 🚧 | 🧪 | 🧪 | system, SystemUI, launcher, upslide, Settings | На OS 5 framework не содержит нужных классов/полей (`SUPPORT_VIVO_MULTI_TASK`, `VivoMultiTaskConstants`) — в build 227 хуки пытаются ставиться и пишут ошибки. Нужен гейт `SDK>=36` / `isSupported()` и безопасный пропуск на OS 5 (WIP). |
| `launcher_genie_anim` | Анимация Genie | 🚧 | 🧪 | 🧪 | com.bbk.launcher2 | На OS 5 нет `SurfaceControl.Transaction.setPerspective`; в build 227 движок отключается. Нужен affine-fallback (`setMatrix` без perspective) — WIP. На OS 6+ используется projective-режим, требует проверки. |
| `window_style_effects` | Эффекты окон (Window Style) | 🚧 | 🧪 | 🧪 | system, SystemUI, launcher, MoodCube | Пользователь сообщает, что не работает на OS 5. Хуки MoodCube/Launcher/Lockscreen установлены, но требуется живая проверка панели MoodCube, записи маски, применения на launcher/lockscreen/SystemUI. |
| `volte_vowifi` | Разблокировка VoLTE/VoWiFi | 🚧 | ❔ | ❔ | Settings (`com.android.settings`) | Build 227 принудительно включает переключатели (не настоящие). WIP-переписывание на реальные переключатели (`ImsMmTelManager`) приостановлено; ждёт доработки и теста. |
| `core_patch` | Патч установки APK (Core Patch) | ❔ | ❔ | ❔ | system | Превью в приложении было заглушкой `Generic`; добавление реальной сцены — в работе. |
| `installer_locker` | Блокировка/перенаправление установщика | ❔ | ❔ | ❔ | system | Превью было заглушкой `Generic`; добавление реальной сцены — в работе. |
| `settings_cask_scroll` | Прокрутка Settings Cask | ❔ | ❔ | ❔ | Settings | Требуется проверка на OS 5/6/7. |
| `launcher_cylinder_fx` | Эффект цилиндра на рабочем столе | ❔ | ❔ | ❔ | com.bbk.launcher2 | Требуется проверка на OS 5/6/7. |
| `launcher_graviboard` | Graviboard | ❔ | ❔ | ❔ | com.bbk.launcher2 | Требуется проверка на OS 5/6/7. |
| `status_bar_double_tap` | Двойной тап по статус-бару | ❔ | ❔ | ❔ | SystemUI | Требуется проверка. |
| `system_font` | Системный шрифт | ❔ | ❔ | ❔ | system/SystemUI | Требуется проверка. |
| `power_menu_plus` | Расширенное меню питания | ❔ | ❔ | ❔ | system/SystemUI | Требуется проверка. |
| `island_aod_music` | Музыка на AOD (островок) | ❔ | ❔ | ❔ | SystemUI | Требуется проверка. |
| `island_glow` | Свечение островка | ❔ | ❔ | ❔ | SystemUI | Требуется проверка. |
| `island_lyric_strip` | Строка текста песни в островке | 🧪 | ❔ | ❔ | SystemUI | Портированы локальные `.mlrc`/`.lrc`, пословная подсветка и фиксы из форка; требуется проверка на OS 5. |
| `island_system_events` | Системные события в островке | ❔ | ❔ | ❔ | SystemUI | Требуется проверка. |
| `yandex_maps_island` | Яндекс Карты в островке | 🧪 | ❔ | ❔ | SystemUI, SystemUIPlugin | Портировано из форка без зависимости от Island All Apps; требуется проверка на OS 5. |
| `player_lyrics` | Текст песни в плеере (Origin Player) | 🧪 | ❔ | ❔ | com.vivo.musicwidgetmix | Портировано из форка, добавлен hot-reload cleanup; требуется проверка на OS 5. |
| `dual_sim_signal_stack` | Два ряда индикаторов SIM | ❔ | ❔ | ❔ | SystemUI | Требуется проверка. |
| `extinguish_screen_off` | Гашение экрана | ❔ | ❔ | ❔ | system/SystemUI | Требуется проверка. |
| `hide_device_admins` | Скрыть администраторов устройства | ❔ | ❔ | ❔ | Settings | Требуется проверка. |
| `hide_rotation_suggestion` | Скрыть предложение поворота | ❔ | ❔ | ❔ | SystemUI | Есть сообщение о проблеме на OS 6 (upstream issue) — проверить. |

> Для всех остальных функций из `FeatureRegistry.kt` статус по умолчанию `❔` — добавьте строку в матрицу, когда берёте функцию в работу или тестируете её.

## Превью функций

| Feature ID | Статус | Заметка |
|---|---|---|
| `launcher_genie_anim` | 🚧 | На main — `Generic`; реальная сцена в WIP |
| `core_patch` | 🚧 | На main — `Generic`; реальная сцена в WIP |
| `installer_locker` | 🚧 | На main — `Generic`; реальная сцена в WIP |
| `volte_vowifi` | 🚧 | На main — `Generic`; реальная сцена в WIP |
| `crt_screen_off` | ✅ (намеренно `null`) | Без сцены по дизайну |

## Известные технические ограничения

- **OriginOS 5 / framework**: в `android.util.VivoFreeformUtil` отсутствуют `SUPPORT_VIVO_MULTI_TASK` и `VivoMultiTaskConstants`; `SurfaceControl.Transaction` имеет 4-float `setMatrix`, но не имеет `setPerspective`.
- **Workbench**: требует классы `com.android.wm.shell.vivomultitask.*` и `VivoMultiTaskConstants`, доступные только на OS 6+ (SDK 36+). На OS 5 все хуки должны пропускаться без ошибок.
- **Window Style**: настройка эффектов хранится в Secure setting `originhooks_ws_effect` и локальных префах `originhooks_ws_local`; панель эффектов находится в `com.vivo.moodcube` (MoodCube), применение — в `WindowStyleLauncherHook` / `WindowStyleLockscreenHook`. Приложение OriginHooks не имеет `WRITE_SECURE_SETTINGS`, поэтому запись Secure-настройки должна идти через процесс с соответствующими правами (MoodCube/system), либо иметь корректный fallback.
- **VoLTE/VoWiFi**: реальное состояние берётся из `ImsMmTelManager` (`isAdvancedCallingSettingEnabled` / `isVoWiFiSettingEnabled`), переключение — через `setAdvancedCallingSettingEnabled` / `setVoWiFiSettingEnabled`. Принудительное `isChecked=true` и игнорирование выключения недопустимы.

## Как обновлять матрицу

1. В PR, который меняет поддержку ОС, обновите нужные ячейки и приложите результат теста (устройство, OS, build).
2. Если функция добавлена впервые — добавьте строку с feature ID из `FeatureRegistry.kt`.
3. Если функция сломана — ставьте 🚧 и создавайте Issue с меткой `bug` + `os5`/`os6`/`os7`.
4. Не ставьте ✅ без фактической проверки на устройстве.
