package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class SenkoHabitsTest {
    @Test fun noRawNotesOrSecrets() {
        assertNull(senkoHabit(AssistantCommand.Note("private")))
        assertNull(senkoHabit(AssistantCommand.Torch(true)))
        assertEquals(SenkoHabit.Linux, senkoHabit(AssistantCommand.Page.Terminal))
        assertEquals(SenkoHabit.Apps, senkoHabit(AssistantCommand.OpenApp("Example")))
    }
    @Test fun preferenceRequiresRepeatedUse() {
        assertNull(senkoPreferredHabit(emptyMap()))
        assertNull(senkoPreferredHabit(mapOf(SenkoHabit.Linux to 2)))
        assertNull(senkoPreferredHabit(mapOf(SenkoHabit.Linux to 4, SenkoHabit.Apps to 4)))
        assertEquals(SenkoHabit.Linux, senkoPreferredHabit(mapOf(SenkoHabit.Linux to 4, SenkoHabit.Apps to 2)))
    }
}
