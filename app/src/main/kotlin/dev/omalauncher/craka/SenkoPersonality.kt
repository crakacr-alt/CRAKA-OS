package dev.omalauncher.craka

import android.content.SharedPreferences

internal class SenkoConversation {
    private var model: String? = null
    private var history = emptyList<Message>()
    private var revision = SenkoMemory.revision

    @Synchronized fun read(prefs: SharedPreferences, model: String): List<Message> {
        if (revision != SenkoMemory.revision || this.model != model) {
            revision = SenkoMemory.revision
            this.model = model
            history = SenkoMemory.read(prefs)
        }
        return history.toList()
    }

    @Synchronized fun remember(model: String, question: String, answer: String, expectedRevision: Long) {
        if (expectedRevision != SenkoMemory.revision || revision != expectedRevision || this.model != model) return
        if (looksLikeSecret(question) || looksLikeSecret(answer) || question.isBlank() || answer.isBlank()) return
        history = (history + Message("user", question.take(600)) + Message("assistant", answer.take(900))).takeLast(6)
    }

    @Synchronized fun clear() { history = emptyList(); model = null; revision = SenkoMemory.revision }
}

internal sealed interface SenkoProfileCommand {
    data class Name(val value: String) : SenkoProfileCommand
    data class Style(val value: String) : SenkoProfileCommand
    data object ClearChat : SenkoProfileCommand
}

internal fun senkoProfileCommand(input: String): SenkoProfileCommand? {
    val text = input.trim()
    if (looksLikeSecret(text) || text.any(Char::isISOControl)) return null
    if (normalizeAssistantText(text).trimEnd('.', '!', '?') in setOf("очисти историю чата", "забудь наш разговор", "clear chat history", "forget this conversation"))
        return SenkoProfileCommand.ClearChat
    Regex("^(?:зови меня|называй меня|call me) +(.{1,40})$", RegexOption.IGNORE_CASE).matchEntire(text)?.let {
        val name = it.groupValues[1].trim().trimEnd('.', '!', '?')
        if (name.isNotBlank()) return SenkoProfileCommand.Name(name)
    }
    Regex("^(?:предпочтения общения|communication preferences): *(.{1,300})$", RegexOption.IGNORE_CASE).matchEntire(text)?.let {
        val value = it.groupValues[1].trim()
        if (value.isNotBlank()) return SenkoProfileCommand.Style(value)
    }
    return null
}

internal fun senkoApplyProfile(prefs: SharedPreferences, conversation: SenkoConversation, command: SenkoProfileCommand, ru: Boolean): String =
    when (command) {
        is SenkoProfileCommand.Name -> {
            prefs.edit().putString("user_name", command.value).apply()
            if (ru) "Хорошо, ${command.value}! Буду так к тебе обращаться." else "Okay, ${command.value}! I'll call you that."
        }
        is SenkoProfileCommand.Style -> {
            prefs.edit().putString("personal_style", command.value).apply()
            if (ru) "Сохранила твои предпочтения общения." else "I've saved your communication preferences."
        }
        SenkoProfileCommand.ClearChat -> {
            SenkoMemory.clear(prefs)
            conversation.clear()
            if (ru) "Недавний диалог очищен. Заметки и профиль сохранены." else "Recent chat cleared. Notes and profile are unchanged."
        }
    }
