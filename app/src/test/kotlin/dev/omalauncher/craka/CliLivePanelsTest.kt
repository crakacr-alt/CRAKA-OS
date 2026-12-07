package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class CliLivePanelsTest {
    @Test fun validInputsAndCounters() {
        assertTrue(validGithubLogin("crakacr-alt"))
        assertFalse(validGithubLogin("a/b"))
        assertFalse(validGithubLogin("-a"))
        assertTrue(validWeatherCity("Дубна"))
        assertFalse(validWeatherCity("https://example.org"))
        assertEquals(500L, cliBytesPerSecond(1000, 2000, 2000))
        assertNull(cliBytesPerSecond(-1, 2000, 2000))
        assertNull(cliBytesPerSecond(2000, 1000, 2000))
    }
}
