# CRAKA OS / OmaLauncher — передача разработки

Срез: 7 декабря 2026. GitHub — единый источник актуальных публичных исходников: https://github.com/crakacr-alt/CRAKA-OS.

- `develop`: Community 0.6.1-community, versionCode 10, `io.craka.os.community`.
- `develop-personal`: Personal 0.5.0-personal, versionCode 9, `io.craka.os` (через безопасный шаблон свойств).
- `main` сохранён без изменений; стабильность текущих preview не заявляется. Последний SHA смотрите в соответствующей ветке GitHub: не дублировать самоссылку SHA в коммит.

## Полные ТЗ и фактическое покрытие

- [Дополнение Companion](docs/handoff/CHARACTER_SYSTEM.md) закрепляет требования к персонажу, голосу и событиям агента. [Импорт пакетов](docs/handoff/CHARACTER_PACK_FORMAT.md) поддерживает локальный ZIP версии 1 из системного выбора файлов.

- [Все исходные ТЗ целиком](docs/handoff/FULL_SPECIFICATION.md): Master 2.0 §§1–50, дополнение §§51–60, AI Core §§1–23. Частные имена бизнеса и адреса серверов заменены безопасными примерами.
- [Сделано / частично / не проверено](docs/handoff/PROJECT_STATUS.md), [карта покрытия](ROADMAP.md), [оставшиеся задачи](docs/handoff/TODO.md), [известные проблемы](docs/handoff/KNOWN_BUGS.md).
- [Матрица всех 83 разделов](docs/handoff/SPECIFICATION_MATRIX.md) связывает текущие доказательства с оставшимися проверками для 1.0.
- [Архитектура](docs/handoff/ARCHITECTURE.md), [сборка](docs/handoff/BUILD_GUIDE.md), [проверки](docs/handoff/TEST_REPORT.md), [следующему агенту](docs/handoff/NEXT_AGENT.md).

## Последние изменения

- Системные планы Assistant теперь показывают отдельный локализованный статус каждого шага: выполнен, ошибка, отменён или пропущен. Восемь целевых JVM-тестов и сборка FOSS Debug с lint FOSS/Play прошли на Windows. Полный JVM-набор завершился с 15 сбоями и OWL — с одним сбоем перевода; подробности и ограничения приведены в [отчёте проверок](docs/handoff/TEST_REPORT.md). CI для этого изменения и физическая проверка ещё не подтверждены.

- [Текущая точка продолжения](docs/handoff/CONTINUATION_RU.md) описывает ветки проверок проекта и голосового диалога, доступные сценарии, проверки и открытые задачи релиза.

- В диалоге проекта появились запуск `git diff --check` и Python unittest в выбранном Arch-проекте, отчёт с фактическим кодом завершения и передача сбоя в локальный OpenCode по кнопке. Следующий шаг — связать план, правки и повторную проверку сохраняемой задачей.

- PR #14 и #15 объединены с Community после успешных проверок. PR #11 вошёл через #14. Мастер проверяет запуск OpenCode внутри Arch и обновляет прежние контрольные точки. Результаты и оставшаяся аппаратная проверка приведены в [журнале мастера](docs/handoff/SETUP_PROBE_VALIDATION.md).

- Linux: компактные плоские терминальные кнопки/команды, моноширинные подписи, сдержанные цвета, без градиентов и круглых «AI» плашек. Сохранены функции и зона нажатия от 48dp.
- Исправлены пустые обычные Home-страницы (показываются реальные действия добавления), смещение Dock/PromptBar Linux скрытым pager и перехват вертикальной прокрутки родителем. Есть PagerPagesTest.
- Сохранены наработки предыдущего агента: мастер установки/восстановление Community, Bootstrap и скрипт локальных моделей; Personal AI Core и переводы, исправления lint/permissions.
- Community: 15 целевых тестов прошли. Personal: 20 целевых тестов прошли после уменьшения устаревшего comment baseline. Обе FOSS Debug сборки и lint FOSS/Play выполнялись успешно.

## Не объявлять готовым

Новый терминальный стиль ещё не просмотрен на устройстве. Ранее был AVD smoke старого UI, но физическая приёмка Galaxy S24 Ultra, Qwen ARM64 inference, полный агентный цикл, приватная CRM и полный стабильный релиз обеих редакций не подтверждены. Полный Linux direct JUnit и ASan результаты из предыдущего UI-этапа относятся к прежнему снимку; ограничения описаны в журнале.

## Git, секреты и продолжение

Перед новой задачей fetch и проверка удалённых изменений. Следующий агент работает отдельной веткой и PR; не force-push и не прямой push main. После этапа коммит, актуализация HANDOFF/статуса, целевые тесты и push.

Личные свойства, пароли и ключи подписи остаются вне Git. Старая локальная история Personal содержит адреса личных серверов в документации; её не публиковать. Для GitHub используется очищенный снимок Personal поверх общей Community-истории. Оригинальные локальные ветки и история сохранены, не переписаны. Приватные настройки заменены `craka-personal.properties.example`.

CI собирает отладочные предварительные APK в Artifacts и сохраняет отчёты; прохождение нового remote workflow требует отдельного подтверждения. Debug-подпись CI не заменяет совместимые ключи владельца. APK с персональными встроенными настройками не публиковать. Релиз 1.0 допустим только после полной приёмки.

## Публикация подтверждена

Обе ветки доступны на GitHub; исходные SHA, безопасность, архив и ссылки CI: [PUBLICATION.md](docs/handoff/PUBLICATION.md). Первые CI завершились ошибкой кэша Gradle; исправление прошло локальную проверку сохранения и повторного использования кэша обеих редакций. Повторный полный CI подтверждён ниже; стабильный релиз не заявлен.

## CI correction — 2026-12-05
Both initial preview runs failed (Community 47531055932; Personal 47532010951) during configuration-cache serialization of preBuild actions. The sherpa check captured a Gradle script property; it now captures a task-local boolean. Freshness checks and configuration caching remain enabled.

After correction, both editions passed local `:app:preFossDebugBuild :app:prePlayDebugBuild -Pcraka.prebuiltNative=true --configuration-cache` twice: cache stored, then reused. This validates the buildscript with local prebuilt libraries; it does not establish full CI or device acceptance. The initial failed runs did not produce preview APKs; the corrected remote runs are documented below.

## Remote CI verified — 2026-12-05

Both corrected preview runs completed successfully at the exact source revisions below. The build jobs report success for JVM/OWL tests, native sanitizers, FOSS debug assembly, FOSS and Play lint, and upload of reports and debug APKs.

| Edition | Tested source | CI run | Preview APK artifact | Reports artifact |
| --- | --- | --- | --- | --- |
| Community | `ca0283f11b7b0486a899831a79f75019e7ea47a3` | [47536120228](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536120228) | [15939719238](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536120228/artifacts/15939719238) | [15940137817](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536120228/artifacts/15940137817) |
| Personal | `fc400e002e9d268dbddf43473471a8cd4053dfcb` | [47536123788](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536123788) | [15940044151](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536123788/artifacts/15940044151) | [15939919660](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47536123788/artifacts/15939919660) |

Job status and artifact metadata were inspected; individual test XML counts and APK contents were not independently inspected. These are debug previews with CI signing, not compatible release updates. Physical S24 Ultra acceptance, latest UI visuals, ARM64 inference and installation/update scenarios remain open. This evidence applies only to the listed source revisions, not later changes.

## Linux workspace refresh — candidate change

Project shortcuts now refresh when the launcher resumes and clear when Linux is stopped or the launcher pauses, rather than retaining stale directory names. Device regression: create, rename and delete a project in Git/Files, return to Linux Home without changing the Linux mode, and verify that the first four shortcuts reflect the current directories. Stop Linux and verify that no stale project shortcut is actionable; restart Linux and verify that the list repopulates. Repeat with portrait/landscape and background/foreground transitions. This candidate has not yet been built or tested on a device.

## Explicit widget navigation and compact Linux layout — candidate

Explicit OWL page actions, workspace intents and Super+1–9 now switch out of Linux Workspace before requesting a widget page; the ordinary repeat-Home path still retains the selected desktop mode. On narrow screens Linux services and AI are placed before project shortcuts. The Linux scroll state survives drawer/panel composition changes, and its bottom inset uses the actual measured prompt-bar height and IME padding. The candidate includes navigation state regression tests. Not yet verified by a completed CI run or physical device. Manual checks: open a widget page via each explicit route, return to Linux via the header, scroll/open/close drawer, check the last row with the keyboard open, and verify portrait/landscape with large fonts.

## Hidden widget isolation and navigation readiness — candidate

The hidden Home pager no longer supplies widget locks or fullscreen/status-bar state while Linux Workspace is visible. Desktop switches deactivate embedded input and clear hidden editing/carry state. Explicit page requests wait up to two seconds for their target slot to become available instead of dropping a request made before the widget pager is loaded. Added a HomeLock regression test. Manual checks: open a fullscreen or locking widget, switch to Linux and verify the status bar and controls, switch back and check the widget; request a page during startup. This code has not been validated by a successful CI run.

CI run [47545626802](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47545626802) failed before Kotlin compilation: Gradle could not resolve the pinned org.jetbrains.kotlin.plugin.compose 2.5.0 plugin in Google, Maven Central or Gradle Plugin Portal. The version catalog and repositories are identical to the previously successful base run. No dependency downgrade or test bypass was applied; the next run will retest resolution and the candidate.

## Native test portability candidate and verified speech recovery

Run [47547159163](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47547159163) built the preview and passed both lint tasks, but both ordinary and sanitizer JVM test executions crashed in host-vt.so (SIGILL at compiler_rt.memcpy.memcpyFast). A host library compiled with native CPU features and restored on a different runner is a plausible cause, not yet proven. The host-only Ghostty build now specifies a baseline CPU; the Android ARM64 target and all tests remain unchanged. The script hash invalidates the existing native dependency cache. A fresh CI run must confirm the fix. PR #2 speech recovery passed all CI steps in [47547463454](https://github.com/crakacr-alt/CRAKA-OS/actions/runs/47547463454) and merged into develop at `77a3b5b87909f449f61ee836e5f322ff634394a8`. Physical device testing remains pending.

## Движок Companion и слои

[Формат v2](docs/handoff/CHARACTER_PACK_FORMAT.md) поддерживает прозрачные PNG/WebP и
отдельные дорожки тела, глаз, рта, ушей и хвоста. Состояния берутся из событий
Assistant, AI Core и Linux Workspace. Импорт v1 остаётся доступен. Тестовый пакет
собирается скриптом `scripts/make-companion-test-pack.py`. Производственные кадры,
физический ARM64-прогон и DeX остаются частью приёмки. PR #24 с отменой фонового
диалога влит после Preview и Release CI.

Привязки слоёв, виземы и правила передачи описаны в [спецификации ассетов](docs/handoff/COMPANION_ASSET_SPEC_RU.md). Полный разбор 26 сбоев Windows находится в [отчёте PR #25](docs/handoff/COMPANION_PR25_TEST_AUDIT.md).

Локальная передача Senko-san v2 содержит 81 цельный кадр RGBA в девяти состояниях. Внешний архив содержит исходники и документацию. Через Android импортируется вложенный ZIP. При отсутствии пакета или отдельно импортированного изображения Assistant сохраняет компактную компоновку без портрета.

## Локальный план проекта

Диалог проекта исследует имена файлов в выбранном каталоге Linux Workspace, показывает шаги локальной модели при её наличии и точные команды обнаруженных проверок. После одобрения приложение сохраняет весь набор в очереди и запускает его последовательно. Журнал хранит шаги и фактические коды выхода. Гостевой OpenCode сохраняет свои правила одобрения редактирования.

Следующий этап — контроль изменений для конкретного задания, восстановление и откат, затем проверка полного цикла с Qwen и OpenCode на ARM64. См. [AI Core](docs/handoff/AI_CORE.md) и [матрицу требований](docs/handoff/SPECIFICATION_MATRIX.md).

## Продолжение одобренной проверки после исправления

PR #30 вошёл в develop после Preview CI #82 и Release Validation #40. PR #31 добавил подготовку и сохранение локального плана, включая отдельный запуск закрытого набора фиксированных проверок. Preview CI #84 и Release Validation #42 прошли. На Windows также прошли R8, Lint для FOSS и Play и сборка FOSS Debug. Сборка запустилась на Android 36.1. Установщик гостевого Arch прервался на DNS внутри тестового AVD, поэтому прогон Qwen и OpenCode на нём ещё не подтверждён.

После успешной повторной проверки из PR #30 цикл теперь продолжает остальные пункты того же одобренного набора. Пройдены 36 целевых JVM-тестов на Windows, включая восстановление идентификатора набора, сохранение фактического результата и остановку при ошибке. Проверки других задач остаются в очереди. См. [AI Core](docs/handoff/AI_CORE.md).

## История выполненных проверок

Очередь сохраняет фактический код выхода каждой попытки и отмечает прерванные попытки, включая потерю процесса. Журнал виден в диалоге проекта и восстанавливается после повторного запуска. Данные прежней версии очереди продолжают открываться. На Windows прошли 37 целевых JVM-тестов и сборка FOSS Debug.

## Типизированные системные планы

В диалоге Assistant можно подтвердить порядок до четырёх действий. План использует встроенный каталог Android и Linux Workspace. Фактические ответы выводятся по шагам. При отказе Android очередной шаг не выполняется. Яркость подтверждается чтением сохранённого параметра. См. [System API](docs/handoff/SYSTEM_API.md).
