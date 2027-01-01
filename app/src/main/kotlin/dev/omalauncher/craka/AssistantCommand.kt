package dev.omalauncher.craka

import java.util.Locale

internal sealed interface AssistantCommand {
    enum class Page : AssistantCommand { Settings, Wifi, Bluetooth, Mobile, Saver, Files, Terminal, Aura, Browser, System, Workspace, LinuxWorkspace, AndroidHome }
    enum class Info : AssistantCommand { Time, Date, Battery, Memory, Storage, Applications }
    enum class Media : AssistantCommand { Play, Pause, Next, Previous }
    data class Torch(val enabled: Boolean) : AssistantCommand
    data class Volume(val percent: Int) : AssistantCommand
    data class Brightness(val percent: Int) : AssistantCommand
    enum class AdjustBrightness : AssistantCommand { Dim, Brighten, Halve }
    data class OpenApp(val name: String, val settings: Boolean = false) : AssistantCommand
    data class VideoSearch(val query: String) : AssistantCommand
    data class Alarm(val hour: Int, val minute: Int) : AssistantCommand
    data class Timer(val seconds: Int) : AssistantCommand
    data class Note(val text: String) : AssistantCommand
    data class Calculate(val lhs: Long, val op: Char, val rhs: Long) : AssistantCommand
}

private val phrases = mapOf(
    AssistantCommand.Page.Settings to setOf("настройки", "открой настройки", "open settings"),
    AssistantCommand.Page.Wifi to setOf("открой настройки wi-fi", "настройки вай фай", "open wi-fi settings", "open wifi settings"),
    AssistantCommand.Page.Bluetooth to setOf("открой настройки bluetooth", "настройки блютуз", "open bluetooth settings"),
    AssistantCommand.Page.Mobile to setOf("настройки мобильной сети", "open mobile network settings"),
    AssistantCommand.Page.Saver to setOf("открой энергосбережение", "open battery saver settings"),
    AssistantCommand.Page.Files to setOf("открой файлы", "открой файловый менеджер", "open files", "open file manager"),
    AssistantCommand.Page.Terminal to setOf("открой терминал", "open terminal"),
    AssistantCommand.Page.LinuxWorkspace to setOf("открой linux", "открой линукс", "переключись на linux", "переключись на линукс", "открой рабочий стол linux", "open linux", "open linux workspace", "switch to linux"),
    AssistantCommand.Page.AndroidHome to setOf("открой android", "открой андроид", "переключись на android", "переключись на андроид", "вернись в android", "open android", "switch to android"),
    AssistantCommand.Page.Aura to setOf("открой настройки стекла", "open glass settings", "open aura"),
    AssistantCommand.Page.Browser to setOf("открой браузер", "open browser"),
    AssistantCommand.Page.System to setOf("покажи состояние системы", "system status", "device status"),
    AssistantCommand.Page.Workspace to setOf("открой рабочий стол", "open workspace"),
    AssistantCommand.Info.Applications to setOf("покажи приложения", "установленные приложения", "show installed apps", "list apps"),
    AssistantCommand.Info.Time to setOf("сколько времени", "который час", "what time is it", "tell me the time"),
    AssistantCommand.Info.Date to setOf("какая сегодня дата", "какое сегодня число", "what is today's date", "what is the date"),
    AssistantCommand.Info.Battery to setOf("сколько заряда", "уровень заряда", "температура батареи", "battery level", "battery status", "battery temperature"),
    AssistantCommand.Info.Memory to setOf("сколько оперативной памяти", "свободная оперативная память", "available memory", "free ram"),
    AssistantCommand.Info.Storage to setOf("сколько свободного места", "свободное место", "free storage", "available storage"),
    AssistantCommand.Media.Play to setOf("включи музыку", "продолжи воспроизведение", "play music", "resume playback"),
    AssistantCommand.Media.Pause to setOf("поставь на паузу", "пауза", "pause music", "pause playback"),
    AssistantCommand.Media.Next to setOf("следующий трек", "next track"),
    AssistantCommand.Media.Previous to setOf("предыдущий трек", "previous track"),
    AssistantCommand.Torch(true) to setOf("включи фонарик", "включить фонарик", "фонарик включи", "turn on the flashlight", "turn on flashlight", "flashlight on"),
    AssistantCommand.Torch(false) to setOf("выключи фонарик", "выключить фонарик", "фонарик выключи", "turn off the flashlight", "turn off flashlight", "flashlight off"),
).flatMap { (command, names) -> names.map { it to command } }.toMap()

private val spaces = Regex("\\s+")
private val percentCommand = Regex("(?:(?:установи |поставь |set )?)(громкость|яркость|volume|brightness)(?: на| to)? (\\d{1,3})(?:\\s*(?:%|процент(?:а|ов)?|percent))?")
private val alarmCommand = Regex("(?:поставь будильник(?: на)?|set (?:an )?alarm(?: for)?) (\\d{1,2})[:. ](\\d{2})")
private val timerCommand = Regex("(?:поставь таймер(?: на)?|запусти таймер(?: на)?|set (?:a )?timer(?: for)?) (\\d{1,4}) (секунд(?:а|у|ы)?|минут(?:а|у|ы)?|seconds?|minutes?)")
private val exactApp = Regex("(?:открой приложение|запусти приложение|open app|launch app|открой настройки приложения|open app settings for) ([\\p{L}\\p{N}][\\p{L}\\p{N} ._&+’-]{0,79})")

internal fun normalizeAssistantText(text: String): String = text.trim().lowercase(Locale.ROOT)
    .replace('ё', 'е').replace(spaces, " ").trimEnd('.', '!', '?')

internal fun fastAssistantCommand(input: String): AssistantCommand? {
    val text = normalizeAssistantText(input)
    phrases[text]?.let { return it }
    videoSearchCommand(input)?.let { return it }
    val youtubeAlias = text in setOf("youtube", "ютуб", "ютьюб", "you tube") && !input.trimEnd().endsWith('?')
    if (input.none(Char::isISOControl) && (youtubeAlias ||
            text in setOf("открой youtube", "открой ютуб", "открой ютьюб", "включи youtube", "включи ютуб", "open youtube"))) {
        return AssistantCommand.OpenApp("youtube")
    }
    percentCommand.matchEntire(text)?.let {
        val (property, value) = it.destructured
        val percent = value.toInt().takeIf { number -> number in 0..100 } ?: return null
        return if (property == "громкость" || property == "volume") AssistantCommand.Volume(percent)
        else AssistantCommand.Brightness(percent)
    }
    alarmCommand.matchEntire(text)?.let {
        val (hours, minutes) = it.destructured
        val hour = hours.toInt().takeIf { number -> number in 0..23 } ?: return null
        val minute = minutes.toInt().takeIf { number -> number in 0..59 } ?: return null
        return AssistantCommand.Alarm(hour, minute)
    }
    timerCommand.matchEntire(text)?.let {
        val (value, unit) = it.destructured
        val seconds = value.toInt() * if (unit.startsWith("мин") || unit.startsWith("min")) 60 else 1
        return seconds.takeIf { number -> number in 1..86400 }?.let(AssistantCommand::Timer)
    }
    exactApp.matchEntire(text)?.let {
        return AssistantCommand.OpenApp(it.groupValues[1], text.startsWith("открой настройки приложения ") || text.startsWith("open app settings for "))
    }
    Regex("(?:сколько будет|посчитай|calculate|what is) ([-+]?\\d{1,9}) *([+*/×÷-]) *([-+]?\\d{1,9})")
        .matchEntire(text)?.let {
            val (left, operator, right) = it.destructured
            return AssistantCommand.Calculate(left.toLong(), operator.single(), right.toLong())
        }
    Regex("^(?:запиши заметку|создай заметку|запомни|remember|take a note|save a note)[: ]+(.{1,1200})$", RegexOption.IGNORE_CASE)
        .matchEntire(input.trim())?.let { return AssistantCommand.Note(it.groupValues[1].trim()) }
    return explicitAppRequest(input)
}

private val videoSearch = Regex(
    "^(?:(?:открой|включи|запусти)\\s+(?:youtube|ютуб)\\s+и\\s+найди(?:\\s+видео)?|найди\\s+(?:на|в)\\s+(?:youtube|ютубе?)(?:\\s+видео)?|(?:open|launch)\\s+youtube\\s+and\\s+(?:search for|find)(?:\\s+videos? (?:about|on))?|search\\s+youtube\\s+for)[: ]+(.{1,200})$",
    RegexOption.IGNORE_CASE,
)

internal fun videoSearchCommand(input: String): AssistantCommand.VideoSearch? {
    if (input.any(Char::isISOControl)) return null
    val query = videoSearch.matchEntire(input.trim())?.groupValues?.get(1)?.trim()?.takeIf(String::isNotBlank)
        ?: return null
    return AssistantCommand.VideoSearch(query)
}

internal fun assistantAppAlias(name: String): String? = when (normalizeAssistantText(name)) {
    "youtube", "ютуб" -> "com.google.android.youtube"
    "chrome", "хром" -> "com.android.chrome"
    "telegram", "телеграм", "телега" -> "org.telegram.messenger"
    "whatsapp", "ватсап", "вотсап", "вацап" -> "com.whatsapp"
    "chatgpt", "чат гпт", "чатгпт" -> "com.openai.chatgpt"
    "vk", "вк", "вконтакте" -> "com.vkontakte.android"
    else -> null
}

private val workspaceVerb = Regex("^(?:создай|сделай|добавь|подготовь|create|build|make|add) ")
private val workspaceObject = Regex("(?:виджет|рабоч(?:ий стол|ее пространство)|панел|widget|workspace|dashboard|panel)")

internal fun assistantWorkspaceRequest(text: String): Boolean {
    val normalized = normalizeAssistantText(text)
    return workspaceVerb.containsMatchIn(normalized) && workspaceObject.containsMatchIn(normalized)
}

internal fun assistantPersona(name: String, russian: Boolean): String {
    val character = if (name.equals("Senko-san", ignoreCase = true) || name.equals("Сенко-сан", ignoreCase = true)) {
        "You are Senko-san, a warm, attentive fox-themed engineering assistant. Be friendly and informal, practical, and honest. Do not pretend to have acted or observed anything you have not."
    } else "You are a practical engineering assistant. Be helpful, concise and honest."
    return character + if (russian) " Reply in Russian using informal ты unless the user requests another language." else " Reply in English unless the user requests another language."
}
