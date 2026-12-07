package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class SenkoSystemTest {
    @Test fun bindingIsNotJustRole() {
        assertEquals(AssistantBinding.Active, assistantBinding(true, true, true))
        assertEquals(AssistantBinding.WaitingForService, assistantBinding(true, true, false))
        assertEquals(AssistantBinding.NotSelected, assistantBinding(true, false, false))
        assertEquals(AssistantBinding.Unavailable, assistantBinding(false, false, false))
    }
    @Test fun notificationGate() {
        assertTrue(senkoNotificationAllowed(true, 32, false, false))
        assertFalse(senkoNotificationAllowed(true, 33, false, false))
        assertTrue(senkoNotificationAllowed(true, 33, true, false))
        assertFalse(senkoNotificationAllowed(true, 33, true, true))
        assertFalse(senkoNotificationAllowed(false, 33, true, false))
    }
}
