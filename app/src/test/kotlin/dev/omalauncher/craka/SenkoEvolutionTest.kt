package dev.omalauncher.craka

import dev.omalauncher.voice.MouthShape
import org.junit.Assert.*
import org.junit.Test

class SenkoEvolutionTest {
    @Test fun idleSchedule() {
        assertEquals(CharacterPose.Idle, senkoIdlePose(0, 10))
        assertEquals(CharacterPose.Read, senkoIdlePose(22, 10))
        assertEquals(CharacterPose.Sit, senkoIdlePose(50, 10))
        assertEquals(CharacterPose.Sleep, senkoIdlePose(180, 10))
        assertEquals(CharacterPose.Sleep, senkoIdlePose(60, 2))
    }

    @Test fun nativeLayerTracksAndVisemes() {
        val body = CharacterTrack(listOf("b"), 0, true)
        val tail = CharacterTrack(listOf("t0", "t1"), 2, true)
        val character = LayeredCharacter(100, 100, "idle", "idle",
            mapOf("idle" to mapOf(CharacterZone.Body to body, CharacterZone.Tail to tail)),
            emptyMap(), visemes = mapOf("rest" to "rest", "a" to "open"))
        val live = nativeCharacterPaths(character, CharacterPose.Speak, 600, CharacterQuality.Reduced, MouthShape.Open)
        assertEquals("t1", live[CharacterZone.Tail])
        assertEquals("open", live[CharacterZone.Mouth])
        val still = nativeCharacterPaths(character, CharacterPose.Speak, 600, CharacterQuality.Static, MouthShape.Open)
        assertEquals("t0", still[CharacterZone.Tail])
        assertEquals("rest", still[CharacterZone.Mouth])
    }
}
