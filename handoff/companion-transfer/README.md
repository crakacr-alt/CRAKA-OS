# CRAKA OS — передача Codex

Полный исходный архив CRAKA_Transfer_Full.zip сохранён в 25 бинарных частях (2 МиБ, последняя меньше). Размер 52 216 361 байт, 91 файл. SHA-256: `b18a9cdee87cb86ef6463f5d2ea47bc752c8b50ac9a6d2c3448f52f2265bacb0`.

В отдельной рабочей копии на B: получи ветку `chatgpt/companion-handoff-assets`. Из каталога handoff/companion-transfer выполни:
```powershell
python .\assemble_transfer.py "B:\CRAKA-Assets\CRAKA_Transfer_Full.zip"
Expand-Archive -LiteralPath "B:\CRAKA-Assets\CRAKA_Transfer_Full.zip" -DestinationPath "B:\CRAKA-Assets\Companion-Handoff"
```
Скрипт проверяет размер, SHA-256 и ZIP CRC, не перезаписывает существующий файл. Распаковывай только в новый каталог. Не объединяй ветку с develop ради переноса ресурсов. Читай 00_CODEX_PROMPT_RU.txt и 00_READ_FIRST_RU.md из архива, используй все референсы и техническую документацию. Старый chibi — антипример графики, не финальный арт. Новый детализированный набор кадров не изготовлен. Android Companion ещё требует интеграции, тестов и аппаратной приёмки. Не публикуй сторонние материалы без соответствующих прав. Храни пакеты персонажей отдельно от базового APK. Код Codex и main не изменены.

Резервная копия исходного ZIP также находится в закрытой папке владельца Google Drive, не опубликована.
