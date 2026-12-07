package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class DeveloperToolkitTest {
    @Test fun explicitNavigationOnly() {
        assertEquals(DeveloperTool.Servers, developerToolRequest("Открой SSH"))
        assertEquals(DeveloperTool.Monitor, developerToolRequest("Открой мониторинг серверов"))
        assertEquals(DeveloperTool.Git, developerToolRequest("Open git"))
        assertNull(developerToolRequest("ssh root@example.org"))
        assertNull(developerToolRequest("открой ssh и выполни reboot"))
    }

    @Test fun monitorFailsIfAnIntermediateCommandFails() {
        assertTrue(SERVER_STATUS_COMMAND.startsWith("set -e;"))
    }

    @Test fun boundedPlainOutput() {
        assertEquals("ok\n", cleanServerReport("ok\u001b\u202e\n"))
        assertEquals(16384, cleanServerReport("x".repeat(20000)).length)
    }
}
