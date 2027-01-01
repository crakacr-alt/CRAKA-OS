package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class CoreRuntimeRecoveryTest {
    private val device = CoreDevice(8 * CORE_GIB, 12 * CORE_GIB, false, 0, 80, false, false, 8)

    @Test fun bareYoutubeNamesOpenTheInstalledAppWithoutTheModel() {
        listOf("ютуб", "ЮТЬЮБ", "YouTube", "you tube", " youtube! ", "открой youtube").forEach {
            assertEquals(AssistantCommand.OpenApp("youtube"), fastAssistantCommand(it))
        }
        assertEquals("com.google.android.youtube", assistantAppAlias("youtube"))
        for (request in listOf("Что такое ютуб?", "расскажи про youtube", "youtube?", "ютуб настройки", "не открывай ютуб", "youtube\n")) {
            assertNull(request, fastAssistantCommand(request))
        }
    }

    @Test fun reportsDistinctDeviceReasonsWithoutRelaxingSafety() {
        assertNull(corePause(device, 3 * CORE_GIB))
        assertEquals(CorePause.Thermal, corePause(device.copy(thermal = 3)))
        assertEquals(CorePause.Battery, corePause(device.copy(battery = 10)))
        assertNull(corePause(device.copy(battery = 5, charging = true)))
        assertEquals(CorePause.LowMemory, corePause(device.copy(lowMemory = true)))
        assertEquals(CorePause.ModelMemory, corePause(device.copy(available = 4 * CORE_GIB), 3 * CORE_GIB))
        assertNull(corePause(device.copy(available = 4 * CORE_GIB), CORE_GIB))
        assertEquals(null, coreBudget(device.copy(lowMemory = true), CORE_GIB, CoreProfile.Eco))
        assertEquals(null, coreBudget(device.copy(thermal = 3), CORE_GIB, CoreProfile.Eco))
    }

    @Test fun startupOutputIsReducedToCategoriesOnly() {
        assertEquals(CoreStartupProblem.Memory, coreStartupProblem("error: cannot allocate memory"))
        assertEquals(CoreStartupProblem.Port, coreStartupProblem("Address already in use"))
        assertEquals(CoreStartupProblem.Engine, coreStartupProblem("error while loading shared libraries"))
        assertEquals(CoreStartupProblem.Model, coreStartupProblem("unknown model architecture"))
        assertNull(coreStartupProblem("api-key=REDACTED local prompt"))
        assertNull(coreStartupProblem("model loaded"))
        assertNull(coreStartupProblem("proot warning: permission denied reading proc metadata"))
        assertNull(coreStartupProblem("GLIBC_2.38 compatibility probe"))
    }

    @Test fun recoveryNeverRaisesResourcesOrRetriesIncompatibleFiles() {
        assertEquals(CoreBudget(2, 2048), coreRetryBudget(CoreBudget(6, 8192)))
        assertEquals(CoreBudget(1, 1024), coreRetryBudget(CoreBudget(1, 1024)))
        assertTrue(coreStartupRetry(CoreStartupProblem.Unknown))
        assertTrue(coreStartupRetry(CoreStartupProblem.TimedOut))
        assertTrue(coreStartupRetry(CoreStartupProblem.Memory))
        assertTrue(coreStartupRetry(CoreStartupProblem.Port))
        assertFalse(coreStartupRetry(CoreStartupProblem.Model))
        assertFalse(coreStartupRetry(CoreStartupProblem.Engine))
    }
    @Test fun startupReadinessRequiresExactStructuredModelId() {
        assertTrue(coreReadyModel("""{"data":[{"id":"qwen3.5-0.8b"}]}""", "qwen3.5-0.8b"))
        assertFalse(coreReadyModel("""{"data":[{"id":"other-qwen3.5-0.8b"}]}""", "qwen3.5-0.8b"))
        assertFalse(coreReadyModel("""{"error":"qwen3.5-0.8b"}""", "qwen3.5-0.8b"))
        assertFalse(coreReadyModel("not-json", "qwen3.5-0.8b"))
    }

    @Test fun popupHasTimeForOneStartupRetryAndGeneration() {
        assertTrue(coreAssistantDeadline(false) >= CORE_STARTUP_ATTEMPT_MS * 2 + 90_000L)
        assertTrue(coreAssistantDeadline(true) > coreAssistantDeadline(false))
        assertEquals(CORE_LOCAL_REPLY_MS, coreAssistantDeadline(false))
    }
}
