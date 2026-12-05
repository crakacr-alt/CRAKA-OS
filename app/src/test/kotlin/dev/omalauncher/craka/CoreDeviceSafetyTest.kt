package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class CoreDeviceSafetyTest {
    private val device = CoreDevice(8 * CORE_GIB, 12 * CORE_GIB, false, 0, 80, false, false, 8)

    @Test fun loadedModelsDoNotNeedToReserveTheFullModelAgain() {
        val remaining = device.copy(available = CORE_GIB / 2)
        assertTrue(coreInferenceAllowed(remaining))
        assertNull(coreBudget(remaining, 3 * CORE_GIB, CoreProfile.Balanced))
    }

    @Test fun allNewRequestsRespectBatteryMemoryAndThermalLimits() {
        assertFalse(coreInferenceAllowed(device.copy(lowMemory = true)))
        assertFalse(coreInferenceAllowed(device.copy(thermal = 3)))
        assertFalse(coreInferenceAllowed(device.copy(battery = 10)))
        assertTrue(coreInferenceAllowed(device.copy(battery = 5, charging = true)))
        assertEquals(CoreBudget(4, 8192), coreBudget(device, 3 * CORE_GIB, CoreProfile.Balanced))
    }
}
