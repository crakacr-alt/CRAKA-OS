package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class SenkoPersonalityTest {
    @Test fun explicitProfileCommands() {
        assertEquals(SenkoProfileCommand.Name("Иван"), senkoProfileCommand("Зови меня Иван!"))
        assertEquals(SenkoProfileCommand.Style("Короткие ответы"), senkoProfileCommand("Предпочтения общения: Короткие ответы"))
        assertEquals(SenkoProfileCommand.ClearChat, senkoProfileCommand("Очисти историю чата"))
        assertNull(senkoProfileCommand("как меня зовут?"))
        assertNull(senkoProfileCommand("Зови меня " + "x".repeat(41)))
    }
    @Test fun contextSensitiveReactions() {
        assertEquals(CharacterPose.Cry, senkoEmotion("Мне грустно"))
        assertEquals(CharacterPose.Sit, senkoEmotion("Я устал"))
        assertEquals(CharacterPose.Laugh, senkoEmotion("Спасибо"))
        assertEquals(CharacterPose.Idle, senkoEmotion("Открой терминал"))
    }
}
