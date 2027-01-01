package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class SenkoVoicePolicyTest {
    @Test fun senkoDefaults() {
        val profile = AssistantVoiceProfile.Senko
        assertEquals(0, senkoVoiceId(profile, -1))
        assertEquals(4, senkoVoiceId(profile, 4))
        assertEquals(0, senkoVoiceId(profile, 100))
        assertEquals(0, senkoVoiceId(profile, 5))
        assertEquals(5, senkoVoiceCount(profile))
        assertTrue(senkoNeuralOnly(profile))
        assertFalse(senkoNeuralOnly(AssistantVoiceProfile.Jarvis))
        assertEquals(5, senkoVoiceId(AssistantVoiceProfile.Jarvis, 5))
        assertEquals(10, senkoVoiceCount(AssistantVoiceProfile.Custom))
        assertEquals(.864f, senkoVoiceRate(profile, true), .001f)
        assertEquals(.90f, senkoVoiceRate(profile, false), .001f)
        assertEquals(1.12f, senkoVoicePitch(profile, false), .001f)
        assertEquals(1.22f, senkoVoicePitch(profile, true), .001f)
    }
    @Test fun automaticLanguageAndStop() {
        assertEquals("ru-RU", assistantVoiceLanguage("Доброе утро", "en-US"))
        assertEquals("en-US", assistantVoiceLanguage("Hello world", "ru-RU"))
        assertTrue(isAssistantDialogueStop("Стоп!"))
        assertFalse(isAssistantDialogueStop("Открой терминал"))
    }
}
