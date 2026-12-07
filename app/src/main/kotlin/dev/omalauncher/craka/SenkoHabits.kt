package dev.omalauncher.craka

import android.content.SharedPreferences

internal enum class SenkoHabit { Linux, Files, Apps, Device, Media, Clock }

internal fun senkoHabit(command: AssistantCommand?): SenkoHabit? = when (command) {
    AssistantCommand.Page.LinuxWorkspace, AssistantCommand.Page.Terminal, AssistantCommand.Page.Workspace -> SenkoHabit.Linux
    AssistantCommand.Page.Files -> SenkoHabit.Files
    AssistantCommand.Info.Applications, is AssistantCommand.OpenApp -> SenkoHabit.Apps
    AssistantCommand.Page.System, AssistantCommand.Info.Battery, AssistantCommand.Info.Memory, AssistantCommand.Info.Storage -> SenkoHabit.Device
    is AssistantCommand.Media, is AssistantCommand.VideoSearch -> SenkoHabit.Media
    is AssistantCommand.Alarm, is AssistantCommand.Timer, AssistantCommand.Info.Time, AssistantCommand.Info.Date -> SenkoHabit.Clock
    else -> null
}

internal fun senkoPreferredHabit(counts: Map<SenkoHabit, Int>): SenkoHabit? {
    val ordered = counts.entries.sortedWith(compareByDescending<Map.Entry<SenkoHabit, Int>> { it.value }.thenBy { it.key.ordinal })
    val best = ordered.firstOrNull() ?: return null
    if (best.value < 3 || (ordered.getOrNull(1)?.value ?: 0) >= best.value) return null
    return best.key
}

internal object SenkoHabits {
    private fun key(habit: SenkoHabit) = "senko_habit_" + habit.name

    @Synchronized fun observe(prefs: SharedPreferences, command: AssistantCommand?) {
        if (!prefs.getBoolean("senko_learning", false)) return
        val habit = senkoHabit(command) ?: return
        prefs.edit().putInt(key(habit), (prefs.getInt(key(habit), 0).coerceIn(0, 99) + 1).coerceAtMost(100)).apply()
    }

    fun preferred(prefs: SharedPreferences): SenkoHabit? {
        if (!prefs.getBoolean("senko_learning", false)) return null
        return senkoPreferredHabit(SenkoHabit.entries.associateWith { prefs.getInt(key(it), 0) })
    }

    @Synchronized fun clear(prefs: SharedPreferences) {
        val edit = prefs.edit()
        SenkoHabit.entries.forEach { edit.remove(key(it)) }
        edit.apply()
    }

    fun hint(prefs: SharedPreferences, ru: Boolean): String? = when (preferred(prefs)) {
        SenkoHabit.Linux -> if (ru) "Могу помочь открыть Linux или терминал. Нужно?" else "Want help opening Linux or the terminal?"
        SenkoHabit.Files -> if (ru) "Могу открыть файловый менеджер." else "I can open your file manager."
        SenkoHabit.Apps -> if (ru) "Могу найти нужное приложение." else "I can help find an app."
        SenkoHabit.Device -> if (ru) "Хочешь посмотреть состояние телефона?" else "Want to check device status?"
        SenkoHabit.Media -> if (ru) "Могу помочь с музыкой." else "I can help with music."
        SenkoHabit.Clock -> if (ru) "Нужен будильник или таймер?" else "Need an alarm or timer?"
        null -> null
    }
}
