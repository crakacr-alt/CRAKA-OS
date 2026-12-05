package dev.omalauncher.craka

import org.junit.Assert.assertThrows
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
}
