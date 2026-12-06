# Инвентаризация клипов Senko-san

Проверка от 7 декабря 2026 года по комплекту разработчика v1 и художественному пакету v2. В комплекте v1 подтверждены 62 файлов WebP и 3458 декодированных кадров. Размеры, число кадров и SHA-256 совпали с манифестом. Колонка с кадрами показывает декодированное и уникальное число для каждого клипа.

В художественном ZIP v2 проверены 81 уникальный PNG, девять клипов, RGBA 512 × 512 и фактическая прозрачность. Хеш установочного ZIP `b15b21b502d8a98d90b2436d6eab8a9779ac78529dad26863a8e22e6b5d98792`.

Статус относится к детализированному релизному Companion. PARTIAL означает наличие цельных кадров тела и предусмотренного маршрута к клипу v2. Полная покадровая приёмка переходов, плавности, артикуляции и независимых слоёв остаётся открытой. NOT IMPLEMENTED означает отсутствие отдельного художественного клипа v2. Общие `interact` и `emotion` зарегистрированы в v2 как отдельные предварительные реакции.

| Исходный клип | Кадры v1, всего / уникальных | Художественный v2 | Статус |
| --- | ---: | --- | --- |
| `idle` | 80 / 80 | `idle` (9 PNG) | PARTIAL |
| `neutral` | 60 / 60 | — | NOT IMPLEMENTED |
| `sit` | 80 / 80 | — | NOT IMPLEMENTED |
| `lie` | 80 / 80 | — | NOT IMPLEMENTED |
| `sleep` | 80 / 80 | `sleep` (9 PNG) | PARTIAL |
| `stand` | 50 / 50 | — | NOT IMPLEMENTED |
| `wake` | 56 / 56 | — | NOT IMPLEMENTED |
| `walk_left` | 40 / 40 | — | NOT IMPLEMENTED |
| `walk_right` | 40 / 40 | `walk` (9 PNG) | PARTIAL |
| `run_left` | 32 / 32 | — | NOT IMPLEMENTED |
| `run_right` | 32 / 32 | — | NOT IMPLEMENTED |
| `jump` | 44 / 44 | — | NOT IMPLEMENTED |
| `appear` | 44 / 44 | — | NOT IMPLEMENTED |
| `disappear` | 40 / 40 | — | NOT IMPLEMENTED |
| `listen` | 60 / 60 | `listen` (9 PNG) | PARTIAL |
| `talk` | 60 / 60 | `speak` (9 PNG) | PARTIAL |
| `silent` | 60 / 60 | — | NOT IMPLEMENTED |
| `think` | 64 / 64 | `think` (9 PNG) | PARTIAL |
| `idea` | 52 / 52 | — | NOT IMPLEMENTED |
| `work` | 60 / 60 | `work` (9 PNG) | PARTIAL |
| `type` | 48 / 48 | — | NOT IMPLEMENTED |
| `read` | 64 / 64 | — | NOT IMPLEMENTED |
| `write` | 56 / 56 | — | NOT IMPLEMENTED |
| `review` | 60 / 60 | — | NOT IMPLEMENTED |
| `search` | 60 / 60 | — | NOT IMPLEMENTED |
| `open` | 40 / 40 | — | NOT IMPLEMENTED |
| `close` | 40 / 40 | — | NOT IMPLEMENTED |
| `press` | 40 / 40 | — | NOT IMPLEMENTED |
| `point` | 44 / 44 | — | NOT IMPLEMENTED |
| `drag` | 48 / 48 | — | NOT IMPLEMENTED |
| `wave` | 60 / 60 | — | NOT IMPLEMENTED |
| `greet` | 60 / 60 | — | NOT IMPLEMENTED |
| `goodbye` | 60 / 60 | — | NOT IMPLEMENTED |
| `smile` | 60 / 60 | — | NOT IMPLEMENTED |
| `laugh` | 52 / 52 | — | NOT IMPLEMENTED |
| `happy` | 52 / 52 | — | NOT IMPLEMENTED |
| `proud` | 52 / 52 | — | NOT IMPLEMENTED |
| `excited` | 44 / 44 | — | NOT IMPLEMENTED |
| `sad` | 64 / 64 | — | NOT IMPLEMENTED |
| `pout` | 60 / 60 | — | NOT IMPLEMENTED |
| `angry` | 52 / 52 | — | NOT IMPLEMENTED |
| `afraid` | 56 / 56 | — | NOT IMPLEMENTED |
| `surprised` | 44 / 44 | — | NOT IMPLEMENTED |
| `embarrassed` | 60 / 60 | — | NOT IMPLEMENTED |
| `love` | 60 / 60 | — | NOT IMPLEMENTED |
| `hug` | 64 / 64 | — | NOT IMPLEMENTED |
| `kiss` | 56 / 56 | — | NOT IMPLEMENTED |
| `shout` | 44 / 44 | — | NOT IMPLEMENTED |
| `tired` | 64 / 64 | — | NOT IMPLEMENTED |
| `sleepy` | 64 / 64 | — | NOT IMPLEMENTED |
| `bored` | 64 / 64 | — | NOT IMPLEMENTED |
| `curious` | 60 / 60 | — | NOT IMPLEMENTED |
| `tea` | 72 / 72 | — | NOT IMPLEMENTED |
| `success` | 56 / 56 | — | NOT IMPLEMENTED |
| `error` | 56 / 56 | — | NOT IMPLEMENTED |
| `confirm` | 60 / 60 | — | NOT IMPLEMENTED |
| `paused` | 64 / 64 | — | NOT IMPLEMENTED |
| `cancel` | 44 / 44 | — | NOT IMPLEMENTED |
| `low_battery` | 60 / 60 | — | NOT IMPLEMENTED |
| `offline` | 60 / 60 | — | NOT IMPLEMENTED |
| `hot` | 60 / 60 | — | NOT IMPLEMENTED |
| `charging` | 60 / 60 | — | NOT IMPLEMENTED |

Установочный ZIP v2 успешно импортировался в Android-эмуляторе и сохранял свой хеш после перезапуска. Аппаратная приёмка S24 Ultra, DeX, аккумулятора и нагрева остаётся открытой. [Правила экспорта слоёв и визем](COMPANION_ASSET_SPEC_RU.md) · [Результаты эмулятора](COMPANION_RUNTIME.md)
