package dev.omalauncher.craka

import dev.omalauncher.voice.SupertonicModel
import org.junit.Assert.*
import org.junit.Test

class AssistantVoiceProfileTest {
    @Test fun detectsBilingualRepliesAndPreservesTheConfiguredFallback() {
        assertEquals("ru-RU", assistantVoiceLanguage("Ёлка готова", "en-US"))
        assertEquals("en-US", assistantVoiceLanguage("The setup is ready", "ru-RU"))
        assertEquals("ru-RU", assistantVoiceLanguage("42", "ru-RU"))
        assertEquals("en-US", assistantVoiceLanguage("abc абв", "en-US"))
    }

    @Test fun builtInProfilesReferenceAvailableLocalSpeakers() {
        assertEquals(5, AssistantVoiceProfile.entries.size)
        assertTrue(AssistantVoiceProfile.entries.all { it.speaker in 0 until SupertonicModel.VOICES })
    }

    @Test fun translatedArmLibrariesDoNotLoadTheNeuralEngine() {
        assertTrue(SupertonicModel.supportsNativeAbi("arm64-v8a"))
        assertFalse(SupertonicModel.supportsNativeAbi("x86_64"))
        assertFalse(SupertonicModel.supportsNativeAbi(null))
    }

    @Test fun dialogueStopDoesNotMatchOrdinaryRequestsMentioningStop() {
        assertTrue(isAssistantDialogueStop(" Стоп! "))
        assertTrue(isAssistantDialogueStop("Stop listening."))
        assertFalse(isAssistantDialogueStop("How do I stop a service?"))
    }

    @Test fun automaticDialogueKeepsTheSelectedOnDeviceModelAndRejectsLanRouting() {
        val local = ModelSettings(model = "qwen3.5-4b")
        val remote = ModelSettings(endpoint = "http://192.0.2.1:8080/v1", model = "remote")
        assertEquals(local, assistantDialogueModel(local))
        assertEquals(ModelSettings(), assistantDialogueModel(remote))
        assertTrue(assistantDialogueModel(remote).onPhone)
    }
}
