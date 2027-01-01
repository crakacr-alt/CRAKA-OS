package dev.omalauncher.craka
import org.junit.Assert.*
import org.junit.Test
class SenkoCompanionTest {
    @Test fun desktopStageUsesBoundedScreenProportions() {
        assertEquals(120, senkoDesktopStageDp(320))
        assertEquals(216, senkoDesktopStageDp(720))
        assertEquals(250, senkoDesktopStageDp(1000))
    }
    @Test fun portraitRemainsVisibleWhileTextReceivesResponsiveWidth() {
        assertEquals(1f, senkoDesktopPortraitWeight(349f, 1f))
        assertEquals(.8f, senkoDesktopPortraitWeight(316f, 1f))
        assertEquals(.8f, senkoDesktopPortraitWeight(387f, 1.3f))
        assertEquals(.6f, senkoDesktopPortraitWeight(196f, 1f))
        assertEquals(.6f, senkoDesktopPortraitWeight(360f, 2f))
    }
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
