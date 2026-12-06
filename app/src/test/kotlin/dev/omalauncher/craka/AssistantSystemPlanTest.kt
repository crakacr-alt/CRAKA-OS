package dev.omalauncher.craka

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AssistantSystemPlanTest {
    @Test fun onlyAcceptsAnOrderedListOfKnownDistinctActions() {
        assertEquals(listOf(SystemProposal.Linux, SystemProposal.Device),
            parseSystemPlan("""{"actions":["open_linux","read_device_status"]}"""))
        assertNull(parseSystemPlan("""{"actions":["open_linux","execute_shell"]}"""))
        assertNull(parseSystemPlan("""{"actions":["open_linux","open_linux"]}"""))
        assertNull(parseSystemPlan("""{"actions":["open_linux"],"arguments":["external"]}"""))
        assertNull(parseSystemPlan("""{"actions":[{"action":"open_linux"}]}"""))
        assertNull(parseSystemPlan("""{"actions":[]}"""))
        assertNull(parseSystemPlan("""{"actions":["open_linux"]} trailing"""))
    }

    @Test fun failedStepStopsTheRestAndReportsOnlyObservedOutcomes() = runBlocking {
        val executed = mutableListOf<AssistantCommand>()
        val reports = mutableListOf<Pair<SystemProposal, AssistantActionResult>>()
        val failure = AssistantActionResult("permission required", false)
        val success = AssistantActionResult("opened", true)
        runSystemPlan(listOf(SystemProposal.Linux, SystemProposal.Dim, SystemProposal.Device), {
            executed.add(it)
            if (it == AssistantCommand.AdjustBrightness.Dim) failure else success
        }) { step, result -> reports.add(step to result) }
        assertEquals(listOf(AssistantCommand.Page.LinuxWorkspace, AssistantCommand.AdjustBrightness.Dim), executed)
        assertEquals(listOf(SystemProposal.Linux to success, SystemProposal.Dim to failure), reports)
    }

    @Test fun cancellationCannotBecomeASuccessfulToolResult() = runBlocking {
        var reported = false
        try {
            runSystemPlan(listOf(SystemProposal.Dim), { throw CancellationException() }) { _, _ -> reported = true }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertFalse(reported)
        }
    }

    @Test fun relativeBrightnessUsesTheCurrentSettingWithinAndroidBounds() {
        assertEquals(102, brightnessAfterAdjustment(128, AssistantCommand.AdjustBrightness.Dim))
        assertEquals(64, brightnessAfterAdjustment(128, AssistantCommand.AdjustBrightness.Halve))
        assertEquals(255, brightnessAfterAdjustment(248, AssistantCommand.AdjustBrightness.Brighten))
        assertEquals(1, brightnessAfterAdjustment(7, AssistantCommand.AdjustBrightness.Dim))
    }

    @Test fun knownCompoundRequestsNeedNoModelAndKeepTheirOrder() {
        assertEquals(listOf(SystemProposal.Linux, SystemProposal.Device),
            fastSystemPlan("Открой Linux и покажи состояние системы"))
        assertEquals(listOf(SystemProposal.Dim, SystemProposal.Device),
            fastSystemPlan("Dim the screen a bit and system status"))
        assertNull(fastSystemPlan("open linux and start an unknown program"))
        assertNull(fastSystemPlan("open linux and open linux"))
    }

    @Test fun sendsActionRequestsToThePlannerAndLeavesQuestionsForChat() {
        assertTrue(systemPlanRequest("Открой Linux и покажи состояние системы"))
        assertTrue(systemPlanRequest("Слишком ярко"))
        assertTrue(systemPlanRequest("Dim the screen a bit"))
        assertFalse(systemPlanRequest("What is Linux?"))
        assertFalse(systemPlanRequest("Как работает автояркость?"))
    }
}
