package dev.omalauncher.craka

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantSetupProbeTest {
    @Test fun nonemptyModelTextPassesSmokeCheck() {
        requireSetupProbeReply("OK")
        requireSetupProbeReply("Готово.")
    }

    @Test fun emptyOrControlOnlyOutputDoesNotPass() {
        listOf("", " ", "\n\t", "\u0000", "...").forEach { reply ->
            assertThrows(IllegalStateException::class.java) { requireSetupProbeReply(reply) }
        }
    }

    @Test fun existingOpenCodeMustLaunchWithoutReinstalling() = runBlocking {
        assertTrue(setupOpenCode(isInstalled = { true }, install = { error("Unexpected install") }, launches = { true }))
        assertFalse(setupOpenCode(isInstalled = { true }, install = { error("Unexpected install") }, launches = { false }))
    }

    @Test fun freshOpenCodeMustRegisterAndLaunch() = runBlocking {
        var installed = false
        assertTrue(setupOpenCode(isInstalled = { installed }, install = {
            installed = true
            true
        }, launches = { installed }))
    }

    @Test fun incompleteInstallDoesNotRunOpenCode() = runBlocking {
        for (installReportedSuccess in listOf(false, true)) {
            assertFalse(setupOpenCode(isInstalled = { false }, install = { installReportedSuccess }, launches = {
                error("Unexpected launch")
            }))
        }
    }
}
