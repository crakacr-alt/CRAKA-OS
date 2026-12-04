# CRAKA Borealis

Borealis — отдельная тема рабочего стола CRAKA OS для Android. Пакет добавляет оформление OWL, палитру для Arch и терминала, обои с северным сиянием, карточки часов, батареи, проектов и серверов, панель управления и блокнот. Док открывает меню приложений, терминал, проводник, CRAKA AI и центр управления. Кнопки SSH/SFTP, Git, сети и ассистента открывают соответствующие модули CRAKA. Данные входа вводятся в приложении.

## Установка

1. Обновите установленную редакцию CRAKA OS до 0.3.0 или более новой версии. Community и Personal используют разные идентификаторы Android. Для обновления уже установленной редакции используйте APK с тем же идентификатором и подписью.
2. Откройте **Инструменты → Настройки → Пакеты рабочего стола**. Вставьте [ссылку на Borealis](https://github.com/crakacr-alt/CRAKA-OS/releases/download/v0.5.0-community/CRAKA-Borealis.crakapack) или отсканируйте [QR для темы](https://github.com/crakacr-alt/CRAKA-OS/releases/download/v0.5.0-community/CRAKA-Borealis-QR.png).
3. Нажмите **Установить рабочий стол**. По умолчанию новая страница открывается при запуске. Выбрать её можно и позже. Панель доступна из дока, а открытие по свайпу зависит от переключателя при импорте.
4. Чтобы вернуть классическую оболочку и прежнюю палитру, откройте **AURA → Классика**. Можно также вернуть сохранённые пользовательские обои в AURA Studio.

Импорт официальной ссылки использует пакет, встроенный в APK. Для отображения темы интернет не требуется. Появление дока, отклик кнопок и движение бликов учитывают системную настройку анимаций, режим энергосбережения и настройку уменьшенного движения в AURA.

## Обновление Linux

Сборка восстанавливает файл, который включает `.config/foot/foot.ini`, из локальной палитры, даже если пакет шаблонов Omarchy отсутствует. При запуске обнаруженная установленная система Arch используется повторно. Если существующая система не распознана, файлы пользователя сохраняются. Дополнительные пакеты Arch и каталог Omarchy можно скачивать отдельно.

## Обои

Обои созданы встроенным ImageGen и сохранены в `app/src/main/assets/craka/borealis/wallpaper.webp`.

Запрос для ImageGen

> Generate an original 2:3 portrait OLED wallpaper for the CRAKA Borealis mobile engineering desktop. The background will be covered by translucent panels at the top and must also crop beautifully to a centered ultrawide landscape strip. A quiet Nordic fjord at blue hour, near-black navy and graphite teal architecture of mountains, a tall recognizable angular ridge on the right, glacial aquamarine water, and one long, smooth restrained emerald aurora ribbon rising diagonally from the left center toward the top-right. Keep the top 20 percent dark navy and visually quiet, the left middle dark graded indigo for text contrast, concentrate the glass-like mint/teal highlights in mid-to-lower image and the far right. Water softly mirrors the green band, distant shore in deep blue, a tiny muted glacial haze. Sophisticated cinematic photographic realism with a slightly graphic composition. Deep shadows with detail, no intense white, no purple neon, no saturation clipping, no visible people, buildings, branding, controls, clocks, captions, text or watermark. Negative space and clean mountain silhouettes. The image is exclusively a full-bleed wallpaper asset, no UI elements.

Формат запасной палитры совпадает с [секцией цветов Foot в шаблоне Omarchy](https://raw.githubusercontent.com/omacom/omarchy/ac2690cd7be4f47e4a255f5e2e78d904d436b068/default/themed/foot.ini.tpl).
