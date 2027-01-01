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

internal fun senkoVoiceProfile(prefs: android.content.SharedPreferences) =
    AssistantVoiceProfile.entries.firstOrNull { it.name == prefs.getString("voice_profile", null) } ?: AssistantVoiceProfile.Senko

internal fun senkoVoiceId(profile: AssistantVoiceProfile, saved: Int): Int {
    val count = dev.omalauncher.voice.SupertonicModel.VOICES
    val available = if (profile == AssistantVoiceProfile.Senko) dev.omalauncher.voice.SupertonicModel.FEMALE else count
    return saved.takeIf { it in 0 until available } ?: profile.speaker
}

internal fun senkoVoiceId(prefs: android.content.SharedPreferences, profile: AssistantVoiceProfile, language: String) =
    senkoVoiceId(profile, prefs.getInt("local_voice_${profile.name}_$language", profile.speaker))

internal fun senkoVoiceRate(profile: AssistantVoiceProfile, soft: Boolean): Float =
    profile.speed * if (soft) if (senkoNeuralOnly(profile)) .96f else .92f else 1f

internal fun senkoVoicePitch(profile: AssistantVoiceProfile, soft: Boolean): Float =
    if (soft) 1.22f else if (profile == AssistantVoiceProfile.Senko) 1.12f else 1f

internal fun senkoVoiceBudget(device: CoreDevice): Boolean =
    !device.saver && device.thermal < android.os.PowerManager.THERMAL_STATUS_SEVERE &&
        device.battery !in 0..10

internal fun senkoNeuralOnly(profile: AssistantVoiceProfile) = profile == AssistantVoiceProfile.Senko

internal fun senkoVoiceCount(profile: AssistantVoiceProfile) =
    if (senkoNeuralOnly(profile)) dev.omalauncher.voice.SupertonicModel.FEMALE else dev.omalauncher.voice.SupertonicModel.VOICES

internal fun senkoSoftTone(prefs: android.content.SharedPreferences, profile: AssistantVoiceProfile, language: String) =
    prefs.getString("tone_$language", if (senkoNeuralOnly(profile)) "soft" else "clear") == "soft"

internal fun senkoLocalVoiceIssue(
    context: android.content.Context,
    language: String,
    budget: Boolean,
    busy: Boolean,
): Int? {
    val model = dev.omalauncher.voice.SupertonicModel
    return when {
        !model.nativeSupported || !model.speaks(java.util.Locale.forLanguageTag(language).language) -> R.string.senko_neural_unsupported
        model.files.transferring() -> R.string.senko_neural_installing
        !model.files.downloaded(context) -> R.string.senko_neural_missing
        !model.files.on(context) -> R.string.senko_neural_disabled
        !budget -> R.string.senko_neural_paused
        busy -> R.string.senko_neural_busy
        else -> null
    }
}
