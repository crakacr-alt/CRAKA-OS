package dev.omalauncher.craka

import android.os.PowerManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraQualityTest {
    @Test fun highPressureSuspendsEffects() {
        assertEquals(AuraQuality.Off, quality(powerSave = true))
        assertEquals(AuraQuality.Off, quality(thermal = PowerManager.THERMAL_STATUS_MODERATE))
        assertEquals(AuraQuality.Off, quality(battery = 15))
    }

    @Test fun moderatePressureCapsQualityWithoutOverridingOff() {
        assertEquals(AuraQuality.Minimal, quality(lowRam = true))
        assertEquals(AuraQuality.Minimal, quality(thermal = PowerManager.THERMAL_STATUS_LIGHT))
        assertEquals(AuraQuality.Minimal, quality(battery = 25))
        assertEquals(AuraQuality.Off, quality(selected = AuraQuality.Off, lowRam = true))
    }

    @Test fun normalAndUnknownBatteryPreserveSelection() {
        assertEquals(AuraQuality.Enhanced, quality(battery = 26))
        assertEquals(AuraQuality.Standard, quality(selected = AuraQuality.Standard, battery = Int.MIN_VALUE))
    }

    @Test fun disabledMotionAndUnavailableLayersDoNotScheduleFrames() {
        val snowOnly = AuraEffects(aurora = false, particles = false, glow = false)
        assertFalse(snowOnly.animates(AuraQuality.Minimal))
        assertTrue(snowOnly.animates(AuraQuality.Standard))
        assertFalse(snowOnly.copy(snow = false).animates(AuraQuality.Enhanced))
        assertFalse(snowOnly.copy(motion = 0).animates(AuraQuality.Enhanced))
        assertFalse(snowOnly.animates(AuraQuality.Off))
    }

    @Test fun cliUsesGlassWhenEnabled() {
        assertTrue(auraWorkspaceEnabled(true))
        assertFalse(auraWorkspaceEnabled(false))
        assertTrue(cliGlassAlpha(70, true) < cliGlassAlpha(70, false))
        assertTrue(cliGlassAlpha(100, false) < cliGlassAlpha(0, false))
        assertEquals(cliGlassAlpha(100, false), cliGlassAlpha(200, false))
    }

    private fun quality(
        selected: AuraQuality = AuraQuality.Enhanced,
        powerSave: Boolean = false,
        thermal: Int = PowerManager.THERMAL_STATUS_NONE,
        battery: Int = 75,
        lowRam: Boolean = false,
    ) = effectiveAuraQuality(selected, powerSave, thermal, battery, lowRam)
}
