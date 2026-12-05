package dev.omalauncher.craka

import dev.omalauncher.R

internal enum class AssistantVoiceProfile(val label: Int, val speaker: Int, val speed: Float, val manner: String) {
    Senko(R.string.voice_profile_senko, 0, .90f, "Speak warmly and attentively, with a calm, friendly manner."),
    Jarvis(R.string.voice_profile_jarvis, 5, .96f, "Speak calmly and precisely, with restrained technical phrasing."),
    Friday(R.string.voice_profile_friday, 2, 1.04f, "Speak confidently, with direct and practical technical phrasing."),
    Standard(R.string.voice_profile_standard, 1, 1f, "Use a neutral, conversational manner."),
    Custom(R.string.voice_profile_custom, 0, 1f, ""),
}

internal fun assistantVoiceLanguage(text: String, fallback: String): String {
    val letters = text.filter(Char::isLetter)
    if (letters.length < 3) return fallback
    val russian = letters.count { it in 'А'..'я' || it == 'Ё' || it == 'ё' }
    val english = letters.count { it in 'A'..'Z' || it in 'a'..'z' }
    return when {
        russian * 2 > letters.length -> "ru-RU"
        english * 2 > letters.length -> "en-US"
        else -> fallback
    }
}

internal fun isAssistantDialogueStop(text: String): Boolean =
    normalizeAssistantText(text).trimEnd('.', '!', '?', '…') in
        setOf("стоп", "остановись", "хватит", "stop", "stop listening")

internal fun assistantDialogueModel(selected: ModelSettings): ModelSettings =
    if (selected.onPhone) selected else ModelSettings()
