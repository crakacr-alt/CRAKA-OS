# CRAKA OS / OmaLauncher — Personal handoff

Эта ветка содержит Personal. Скопируйте `craka-personal.properties.example` в игнорируемый `craka-personal.properties` перед сборкой, иначе получится Community application ID.

Срез: 5 декабря 2026. GitHub — единый источник актуальных публичных исходников: https://github.com/crakacr-alt/CRAKA-OS.

- `develop`: Community 0.6.1-community, versionCode 10, `io.craka.os.community`.
- `develop-personal`: Personal 0.5.0-personal, versionCode 9, `io.craka.os` (через безопасный шаблон свойств).
- `main` сохранён без изменений; стабильность текущих preview не заявляется. Последний SHA смотрите в соответствующей ветке GitHub: не дублировать самоссылку SHA в коммит.

## Полные ТЗ и фактическое покрытие

- [Все исходные ТЗ целиком](docs/handoff/FULL_SPECIFICATION.md): Master 2.0 §§1–50, дополнение §§51–60, AI Core §§1–23. Частные имена бизнеса и адреса серверов заменены безопасными примерами.
- [Сделано / частично / не проверено](docs/handoff/PROJECT_STATUS.md), [карта покрытия](ROADMAP.md), [оставшиеся задачи](docs/handoff/TODO.md), [известные проблемы](docs/handoff/KNOWN_BUGS.md).
- [Архитектура](docs/handoff/ARCHITECTURE.md), [сборка](docs/handoff/BUILD_GUIDE.md), [проверки](docs/handoff/TEST_REPORT.md), [следующему агенту](docs/handoff/NEXT_AGENT.md).

## Последние изменения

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

Обе ветки доступны на GitHub; исходные SHA, безопасность, архив и ссылки CI: [PUBLICATION.md](docs/handoff/PUBLICATION.md). Первые CI завершились ошибкой кэша Gradle; исправление прошло локальную проверку сохранения и повторного использования кэша обеих редакций. Повторный полный CI ещё не подтверждён; стабильный релиз не заявлен.

## CI correction — 2026-12-05
Both initial preview runs failed (Community 47531055932; Personal 47532010951) during configuration-cache serialization of preBuild actions. The sherpa check captured a Gradle script property; it now captures a task-local boolean. Freshness checks and configuration caching remain enabled.

After correction, both editions passed local `:app:preFossDebugBuild :app:prePlayDebugBuild -Pcraka.prebuiltNative=true --configuration-cache` twice: cache stored, then reused. This validates the buildscript with local prebuilt libraries; it does not establish full CI or device acceptance. Full remote rerun is pending. No current preview APK is available from the failed runs.

## AI Core model transfer cancellation — candidate (Personal)

Model transfers check cancellation immediately after a blocking read, including EOF, before appending bytes; they validate the initial offset and remaining size without overflow. Download publication checks the expected file size and SHA-256, then checks cancellation again before deleting a failed partial or publishing the model. Imported models check cancellation before atomic publication. Existing model paths, catalog and credentials are unchanged. Added four JVM regression tests for resume bounds, oversized input, invalid offsets and cancellation during a read. No completed CI or ARM64 runtime evidence yet for this candidate. On device, pause during transfer and during hash verification, restart and verify that the partial file is retained, no incomplete final GGUF is present and resuming reaches a verified model.

## Local Council UI candidate

Personal now exposes a read-only local AI Council from the console, with optional second installed phone model for Architect and Reviewer, explicit task entry, stage output and cancellation. The bounded review loop rechecks a revised draft and distinguishes a model verdict from actual project tests. No automatic file writes, cloud calls or widget installation. See [COUNCIL_VALIDATION.md](docs/handoff/COUNCIL_VALIDATION.md). CI and physical acceptance pending.

## Offline Vision candidate (Personal)

Added the isolated Vision companion module and CRAKA Home entry, with local CameraX/MediaPipe object detection and 2D Sobel edge overlay. The candidate requires an imported compatible detector model; no Qwen multimodal or voice runtime is claimed. See [CRAKA Vision](docs/handoff/CRAKA_VISION.md) for install, privacy boundaries, known limits and physical acceptance checklist. No release or S24 Ultra validation is claimed.
