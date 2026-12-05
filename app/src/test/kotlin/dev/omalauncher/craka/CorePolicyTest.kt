package dev.omalauncher.craka

import java.net.URI
import org.junit.Assert.*
import org.junit.Test

class CorePolicyTest {
    private val device = CoreDevice(8 * CORE_GIB, 12 * CORE_GIB, false, 0, 80, false, false, 8)

    @Test fun profilesRespectCpuAndContextLimits() {
        assertEquals(CoreBudget(4, 8192), coreBudget(device, 3 * CORE_GIB, CoreProfile.Balanced))
        assertEquals(CoreBudget(6, 8192), coreBudget(device, 3 * CORE_GIB, CoreProfile.Performance))
        assertEquals(CoreBudget(2, 4096), coreBudget(device, 3 * CORE_GIB, CoreProfile.Eco))
        assertEquals(CoreBudget(1, 8192), coreBudget(device.copy(cpus = 1), CORE_GIB, CoreProfile.Performance))
    }

    @Test fun pressureStopsOrReducesInference() {
        assertNull(coreBudget(device.copy(lowMemory = true), CORE_GIB, CoreProfile.Balanced))
        assertNull(coreBudget(device.copy(thermal = 3), CORE_GIB, CoreProfile.Balanced))
        assertNull(coreBudget(device.copy(battery = 10), CORE_GIB, CoreProfile.Balanced))
        assertNull(coreBudget(device.copy(available = 4 * CORE_GIB), 3 * CORE_GIB, CoreProfile.Balanced))
        assertEquals(CoreBudget(2, 4096), coreBudget(device.copy(saver = true), CORE_GIB, CoreProfile.Performance))
        assertNotNull(coreBudget(device.copy(battery = 5, charging = true), CORE_GIB, CoreProfile.Balanced))
    }

    @Test fun aLoadedModelStillRequiresSafeDeviceConditions() {
        assertTrue(coreInferenceAllowed(device.copy(available = CORE_GIB / 2)))
        assertFalse(coreInferenceAllowed(device.copy(lowMemory = true)))
        assertFalse(coreInferenceAllowed(device.copy(thermal = 3)))
        assertFalse(coreInferenceAllowed(device.copy(battery = 10)))
        assertTrue(coreInferenceAllowed(device.copy(battery = 5, charging = true)))
    }

    @Test fun modelSpaceIncludesTransferReserve() {
        assertTrue(hasModelSpace(CORE_GIB / 4 + 500, 1000, 500))
        assertFalse(hasModelSpace(CORE_GIB / 4 + 499, 1000, 500))
        assertFalse(hasModelSpace(CORE_GIB, 1000, 1001))
        assertFalse(hasModelSpace(CORE_GIB, 0, 0))
    }

    @Test fun resumedTransfersRequireTheExactRemainingRange() {
        assertTrue(matchesContentRange("bytes 500-999/1000", 500, 1000))
        assertFalse(matchesContentRange("bytes 0-999/1000", 500, 1000))
        assertFalse(matchesContentRange(null, 500, 1000))
        assertFalse(matchesContentRange("bytes 1000-999/1000", 1000, 1000))
    }

    @Test fun privateEndpointsAcceptLanLoopbackAndVpnOnly() {
        listOf("127.0.0.1", "192.168.1.1", "10.0.0.1", "100.64.0.1", "[::1]", "[fd00::1]").forEach {
            validatePrivateModelEndpoint(URI("http://$it:8080/v1"))
        }
        listOf("8.8.8.8", "100.63.255.255", "100.128.0.1", "[2001:4860:4860::8888]").forEach {
            assertThrows(IllegalArgumentException::class.java) {
                validatePrivateModelEndpoint(URI("http://$it:8080/v1"))
            }
        }
    }
}
