package dev.omalauncher.craka
import org.junit.Assert.*
import org.junit.Test
class SenkoCompanionTest {
    @Test fun explicitCloudRequest() {
        assertEquals("проверь код", senkoCouncilRequest("Совет ИИ: проверь код"))
        assertNull(senkoCouncilRequest("расскажи о совете ИИ"))
        assertNull(senkoCouncilRequest("совет ии: "))
    }
    @Test fun emotionalReaction() {
        assertEquals(CharacterPose.Laugh, senkoEmotion("Спасибо!"))
        assertEquals(CharacterPose.Idle, senkoEmotion("Открой Linux"))
    }
}
