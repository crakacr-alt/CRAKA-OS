package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class SenkoRoutingTest {
    @Test fun explicitOverridesAndLegacyPrefixes() {
        assertEquals(SenkoRoute(SenkoMode.Council, "проверь код", true), senkoRoute(SenkoMode.Local, "Совет ИИ: проверь код"))
        assertEquals(SenkoMode.Local, senkoRoute(SenkoMode.Council, "локально: привет").mode)
        assertEquals(SenkoMode.Hybrid, senkoRoute(SenkoMode.Local, "hybrid: review").mode)
        assertNull(senkoExplicitRoute("hybrid: "))
    }
    @Test fun autoRoutingAndConsent() {
        val simple = senkoRoute(SenkoMode.Auto, "Привет")
        val complex = senkoRoute(SenkoMode.Auto, "Сравни две архитектуры")
        assertEquals(SenkoMode.Local, simple.mode)
        assertEquals(SenkoMode.Hybrid, complex.mode)
        assertFalse(senkoCloudPermitted(complex, true, false))
        assertFalse(senkoCloudPermitted(complex, false, true))
        assertTrue(senkoCloudPermitted(complex, true, true))
        assertTrue(senkoCloudPermitted(senkoRoute(SenkoMode.Local, "совет ии: тест"), true, false))
        assertFalse(senkoCloudPermitted(simple, true, true))
    }
    @Test fun dailyQuotaNeverResetsForClockRollback() {
        assertEquals(2, senkoQuotaUsed("2026-12-07", "2026-12-07", 2))
        assertEquals(0, senkoQuotaUsed("2026-12-07", "2026-12-08", 2))
        assertEquals(2, senkoQuotaUsed("2026-12-07", "2026-12-06", 2))
        assertEquals(0, SenkoQuota(5, 3).remaining)
    }
}
