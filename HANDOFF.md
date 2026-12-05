# Передача разработки CRAKA OS / OmaLauncher

## Этап Linux UI — 5 декабря 2026

Этот раздел заменяет прежние статусы ниже для текущего снимка; старые результаты сохранены как история.

- Переработаны карточки Linux, перенос кнопок, контраст и зоны нажатия от 48 dp. Сохранены Terminal/Setup, Files, Apps, Projects, Git, агенты, Servers, SFTP, Network, Docker/VM и AI.
- Для любой пустой обычной страницы Home показываются существующие действия добавления. Dock/PromptBar Linux больше не следуют смещению скрытого Home pager. Убран перехват вертикального жеста Linux родительским drawer: карточки прокручиваются.
- Community FOSS Debug и lint FOSS/Play после последней правки: BUILD SUCCESSFUL. Linux direct JUnit: 551 started, 4 assumption-skipped, 0 failures (547 успешных); snapshot до последнего удаления modifier homeSwipe. Windows: 546 started, 28 failed, 34 skipped; причины разобраны как POSIX/Windows несовместимости harness, а не успешный общий Gradle-прогон.
- ASan/UBSan direct JUnit по нативным классам: 12 started, 3 assumption-skipped, 0 failures (9 успешных); ghostty без host-библиотеки пропущен. Это не полный штатный Linux Gradle.
- AVD Android 16: обновление Community 0.4.1 code 7 до 0.6.1 code 10 без удаления данных, совместимая подпись; cold start, Linux/Widgets и свайп вправо, portrait/landscape со шрифтом 150%. После удаления homeSwipe вертикальный свайп показывает Projects и AI, drawer не открывается. Crash buffer пуст. Исходные font_scale/rotation восстановлены.
- Подписанный UI Preview Debug находится в outputs текущего чата: CRAKA-OS-Community-0.6.1-ui-preview-debug-arm64.apk; SHA256 E027E9B9A32A730DAA3C84ECEC9D3ABC065A98DDA18C36D558CE0BBEA318B6E3. Не stable и не аппаратная приёмка S24 Ultra.
- Изменения предыдущего агента сохранены в work/checkpoints/previous-agent-{0,1,2}.zip текущего чата. Остались незакоммиченными отдельно от UI. Personal AI Core интеграция продолжается в personal-candidate; пока не объявлять рабочим runtime по факту компиляции.


Состояние на 5 декабря 2026 года. Краткая точка входа для следующего чата Codex. Это не подтверждение готовности к стабильному релизу: Community остаётся preview, а полная приёмка ТЗ не завершена.

## ТЗ и карта проекта

- Главный обзор требований и источников: [`docs/PROJECT_MEMORY.md`](docs/PROJECT_MEMORY.md).
- Проверяемое покрытие требований: [`docs/ROADMAP.md`](docs/ROADMAP.md).
- Архитектура и безопасные точки изменения: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).
- Состояние, известные проблемы и ближайшие действия: [`docs/CURRENT_STATE.md`](docs/CURRENT_STATE.md), [`docs/KNOWN_BUGS.md`](docs/KNOWN_BUGS.md), [`docs/NEXT_STEPS.md`](docs/NEXT_STEPS.md).
- Результаты прогонов: [`docs/CRAKA_TEST_RESULTS.md`](docs/CRAKA_TEST_RESULTS.md), [`RELEASE_PROGRESS.md`](RELEASE_PROGRESS.md).
- Приёмка физического устройства: [`docs/S24_ULTRA_ACCEPTANCE.md`](docs/S24_ULTRA_ACCEPTANCE.md).
- Исходные тексты основного ТЗ, дополнения и AI Core находятся вне репозитория в `.codex/attachments` (идентификаторы источников и их связь с разделами записаны в `docs/PROJECT_MEMORY.md`). Не считать дорожную карту заменой полного ТЗ; перед объявлением 100% пройти все критерии исходных документов.

## Репозитории и Git

**Community — текущая рабочая копия**

- Корень: `C:/Users/Hack2p/Documents/Codex/2026-12-04/new-chat-2/work/CRAKA-OS`
- Ветка: `craka-assistant`
- Последний коммит: `30ba03f` — `Translate the Community workspace, automation and workspace packs`
- Предыдущая опорная точка: `21be335`; последующие коммиты включают функции CRAKA assistant, Linux workspace и переводов.
- На момент передачи новые изменения после `30ba03f` не закоммичены. Сохранять их; не сбрасывать и не заменять рабочие файлы.

Основные незакоммиченные изменения Community:

- `app/src/main/kotlin/dev/omalauncher/craka/AssistantSetup.kt`: сохраняемый мастер установки компонентов, проверка наличия артефактов, обработка ошибок компонентов, прогресс передачи и пауза. Последняя правка в этой сессии была только статической правкой Compose-кода; повторный полный цикл проверки не завершился успешно.
- `app/src/main/kotlin/dev/omalauncher/linux/Bootstrap.kt` и `app/src/main/assets/craka/install-local-model.sh`: staging и продвижение Arch rootfs, восстановление контрольной точки, engine-only путь для AI Core и синхронизация с очередью пакетов.
- `app/src/test/kotlin/dev/omalauncher/linux/BootstrapRecoveryTest.kt`: новые тесты восстановления.
- `app/src/main/res/values*/strings_assistant.xml`: новые строки мастера во всех поддерживаемых локалях.
- `docs/CRAKA_TEST_RESULTS.md`, `docs/CURRENT_STATE.md`, `docs/KNOWN_BUGS.md`, `docs/NEXT_STEPS.md`, новый `RELEASE_PROGRESS.md` и `docs/S24_ULTRA_ACCEPTANCE.md`.

Перед продолжением сверь `git status --short --branch`: срез выше относится к последнему известному статусу на этой сессии.

**Personal — отдельная редакция**

- Исходная копия: `C:/Users/Hack2p/Documents/Codex/2026-12-04/https-github-com-simonschubert-omalauncher-https/work/omalauncher`, ветка `craka-os/personal`, HEAD `f746ad9`.
- Сохранять её незакоммиченные изменения (`Bootstrap.kt`, скрипт модели и файлы `Core*.kt`).
- Отдельный кандидат: `C:/Users/Hack2p/Documents/Codex/2026-12-05/new-chat/work/omalauncher-personal-candidate`, ветка `craka-os/personal-candidate-v9`, HEAD `afd5125`; там находятся Core-ресурсы, переводы, AI Core-код и незакоммиченное изменение `CrakaAi.kt`. Не смешивать две редакции. Кандидат требует отдельной проверки и APK с правильным Personal application ID `io.craka.os`; Community ID — `io.craka.os.community`.

## Уже реализовано (не означает полную приёмку)

- Community: Arch Linux ARM workspace, terminal/files/apps, проекты, Git, серверы/SFTP/network, CRAKA AI workspace, Borealis/OWL и обновления.
- CRAKA AI: базовые локальные/удалённые сценарии, модели GGUF, OpenCode и установки компонентов мастером; полноценные AI Core сценарии и работа на целевом телефоне ещё не подтверждены.
- В предыдущей итерации мастера исправлены расчёт места и владение загрузкой речи. В текущих незакоммиченных правках добавлены попытка восстановления установки и журнал результата по компонентам.
- Коммит `30ba03f` содержит недостающие 90 строковых ключей в 13 локалях (1 170 переводов); AAPT2 и проверка плейсхолдеров прошли.
- Есть Safe Mode, ограниченный реестр системных предложений, заметки и возможность проверить/просмотреть предложения OWL.
- Есть отдельный сценарий аппаратной приёмки S24 Ultra; фактического прогона на физическом S24 Ultra нет.

## Приоритеты продолжения

1. **Пользовательский блокер: экран Linux и пустая страница при свайпе вправо.** Пользователь запускает Community `0.5.0-community`; приложены два скриншота: экран карточек Linux и тот же фон без содержимого после горизонтального свайпа. Переработать навигацию/экран так, чтобы Linux открывал понятный, полезный интерфейс и свайп не вёл на пустое рабочее пространство. Сначала воспроизвести и установить, является ли это пустым слотом `HorizontalPager`, неустановленным workspace/panel, ошибкой загрузки страницы или маршрутизации. Изучить `app/src/main/kotlin/dev/omalauncher/ui/home/Launcher.kt` (переключатель Linux/workspace примерно около строки 369), `Home.kt`, `HomeGrid.kt`, `LinuxWorkspace.kt` и настройки Borealis/desktop. Сохранить переключение между телефонным Home и desktop; не прятать проблему заглушкой. Добавить регрессионную проверку и проверить на установленной версии, затем на новой сборке.
2. Получить надёжный повторный прогон Community тестов: Windows Gradle compilation/release и оба lint завершились успешно, но JVM-задача завершилась 40 падениями. Предыдущий Linux direct-JUnit прогон был чистым только на прежнем снимке; повторный запуск по текущим незакоммиченным исходникам не дошёл до тестов из-за временного каталога/WSL. Разобрать конкретные XML/stack traces и отличить регрессии от несовместимости harness/окружения.
3. Проверить обновление мастера: чистая установка, пауза и продолжение, закрытие/перезапуск процесса, сетевой обрыв, отказ необязательного компонента, повторное открытие экрана и изменение модели выбора. Убедиться, что сохранённые результаты повторно валидируются, прогресс не вводит в заблуждение, а старые Linux-данные безопасны.
4. Завершить Personal AI Core в отдельной копии: исправить реальные компиляционные/интеграционные ошибки, подтвердить правильный application ID/версию, запуск и загрузку модели, совместимость `model.gguf` и CRM. Не переносить автоматически Community-пакетные изменения в Personal без проверки.
5. Пройти каждую строку `docs/ROADMAP.md` и исходного ТЗ; закрыть незавершённые интеграции, память, разрешения/System API, backup/rollback и критерии производительности/безопасности. Не отмечать по наличию кода без фактической проверки.
6. После функциональных исправлений выполнить целевые и полные проверки, собрать/подписать актуальные APK обеих редакций соответствующими сертификатами, проверить установку поверх подходящих версий и данные. Завершить физическую приёмку на S24 Ultra и подготовку стабильного релиза.

## Известные ошибки и сценарии воспроизведения

- **Пустая страница при свайпе вправо с Linux workspace** — воспроизведение по сообщению пользователя на Community `0.5.0-community`: нажать Linux, затем свайпнуть экран вправо; показывается только фон, без виджетов/контента. Зафиксировать точную исходную версию и состояние workspace при следующем доступном запуске. Исправление пока не сделано.
- **Мастер установки** — текущая реализация компилировалась после устранения неэквивалентной ветки `LinuxState.Checking` в `when`. Но тестирование сценариев lifecycle/UI и повторной проверки после этой правки не завершено.
- **JVM-тесты в последнем Windows Gradle прогоне** — `:app:testFossDebugUnitTest`: 545 тестов, 40 failed, 19 skipped. Падения присутствовали в `AgentsTest`, `GpuTest`, `GuestFsTest`, `OmalauncherScriptTest`, `SystemUpdatesTest`, `PhoneFoldersTest`, `ThemeDirsTest`, `EditorTextTest`, `ManagedFilesTest`, `VersionedTest`, `ExamplesTest`, `SecretsTest`; подробности — `app/build/reports/tests/testFossDebugUnitTest/`. Не списывать их на окружение без разбора причин.
- **Direct-JUnit Linux повтор** — текущий запуск не стартовал тесты: WSL не создал подготовленный `/tmp`-каталог при текущем interop-вызове. Исправить runner/каталог или запускать из Linux-контекста и повторить на текущем наборе файлов.
- **Personal checkout APK** ранее объявлял Community package ID и не имел валидной подписи; не выдавать его за APK Personal.
- **Устройство**: физический Galaxy S24 Ultra недоступен через ADB в известном прогоне. AVD ранее использовался для исторических smoke/update проверок, но непосредственно перед паузой `emulator-5554` уже не находился через ADB. На следующей сессии не удалять и не сбрасывать пользовательские AVD/установки без явной необходимости.

## Сборки и тесты: точные известные результаты

- На исходной точке `21be335`: Windows Gradle FOSS Debug, 29 целевых Android JVM-тестов и 255 OWL тестов прошли. Это не проверка текущих незакоммиченных изменений.
- На предыдущем Linux direct-JUnit снимке: 543 passed, 4 assumption-skipped, 0 failed. Это также не текущий снимок.
- Отдельный ASan/UBSan direct-JUnit запуск дал 12 passed; охват ограничен нативными тестами в этом запуске.
- На текущих изменениях Community Gradle дошёл до `:app:assembleFossRelease`; `:app:lintFossDebug` и `:app:lintPlayDebug` прошли; JVM-задача упала указанными 40 тестами. Поэтому весь Gradle-вызов завершился `BUILD FAILED`, хотя APK release был собран. В SARIF lint текущего снимка указаны 2 warning и 171 result без severity; lint-задачи вернули успех, но это не означает нулевые диагностические записи.
- Текущий кандидат Community был скопирован и подписан v3 сертификатом Community: `C:/Users/Hack2p/Documents/Codex/2026-12-05/new-chat/outputs/CRAKA-OS-Community-0.6.1-rc-arm64.apk`. Package `io.craka.os.community`, code 10, `0.6.1-community`, ABI arm64-v8a. `apksigner verify` и проверка 16 KiB zip alignment прошли. SHA-256: `EB9EF8C7B4CC8E3AC266C21D21413C094EB4FBE906C66F8BF7D47081612C234C`. Это подписанный **RC/debug-версия исходников, не 1.0**; обновление/запуск этого APK на AVD не подтверждены. Не перезаписывать исходные или ранее поставленные пользователю APK.
- Ранее исторические APK проходили отдельные update smoke-сценарии; подробности и ограничения сертификатов см. в `docs/CRAKA_TEST_RESULTS.md` и `C:/Users/Hack2p/Documents/Codex/2026-12-05/new-chat/outputs/CRAKA-OS-APK-verification.md`. Эти данные не подтверждают текущий кандидат или актуальный Personal.

## Команды сборки APK

Обычный CI/Linux checkout после подготовки игнорируемых нативных зависимостей и подписывающего локального файла:

```bash
./scripts/fetch-proot.sh
./scripts/fetch-ghostty-vt.sh
./scripts/fetch-sherpa.sh
./gradlew :app:assembleFossRelease
# Для второй редакции — в отдельной Personal-копии после проверки её flavor/applicationId:
./gradlew :app:assembleFossRelease
```

На текущем Windows-хосте для Community в этой сессии применялись установленный Android SDK, JDK 25, локальный JDK 17 toolchain и имеющийся prebuilt-native override:

```powershell
$env:ANDROID_HOME = 'C:/Users/Hack2p/AppData/Local/Android/Sdk'
$env:JAVA_HOME = 'C:/Program Files/Java/jdk-25'
$env:GRADLE_USER_HOME = '<путь к общей локальной папке gradle-cache>'
$jdk17 = '<путь к соседнему work/jdk-17.0.21.1+2>'
.\gradlew.bat --parallel --no-configuration-cache `
  -I <путь-к-craka-win-build.gradle> `
  '-Pcraka.prebuiltNative=true' `
  "-Porg.gradle.java.installations.paths=$jdk17" `
  :app:assembleFossRelease :app:lintFossDebug :app:lintPlayDebug `
  :app:testFossDebugUnitTest :owl:test
```

Локальные prebuilt overrides и файлы подписи — особенности рабочей машины, не коммитить ключи/пароли и не переносить секреты в документацию. Для публикации проверить настройку release signing, package ID, версию, сертификат, `apksigner verify`, `zipalign`, SHA-256 и фактическое обновление поверх соответствующей редакции.

## Активная UI-задача: Linux / пустой экран

Пользователь прямо попросил исправить неудобный экран, показанный при нажатии Linux, и пустой экран при свайпе вправо. У пользователя установлена `0.5.0-community`. Скриншоты из его сообщения — исходная UX-спецификация: первый показывает заголовок CRAKA OS, Linux-карточку, проекты, серверы и CRAKA AI; второй — пустой рабочий стол только с фоном и нижней панелью. Не трактовать проблему как завершённую только потому, что сборка компилируется.

Следующий чат должен начать с целевого чтения текущих незакоммиченных `Launcher.kt`, `Home.kt`, `HomeGrid.kt`, `LinuxWorkspace.kt`, настроек рабочего стола и связанных UI-тестов; не перечитывать весь репозиторий. Воспроизвести переключение/горизонтальный свайп, найти источник пустой страницы, исправить модель страниц или управление состоянием, добавить проверку отсутствия пустого достижимого слота и сделать Linux-экран понятным на телефоне. После пакета изменений проверить целевые тесты, собрать Community, установить/проверить неразрушающим способом на доступном AVD. Сохранность пользовательских рабочих столов, настроек и Linux-данных обязательна.
