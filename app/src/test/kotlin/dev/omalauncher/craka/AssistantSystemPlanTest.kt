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

    @Test fun failedStepReportsEveryStepAndSkipsTheRest() = runBlocking {
        val executed = mutableListOf<AssistantCommand>()
        var report: List<SystemPlanStepReport>? = null
        val failure = AssistantActionResult("permission required", false)
        val success = AssistantActionResult("opened", true)
        runSystemPlan(listOf(SystemProposal.Linux, SystemProposal.Dim, SystemProposal.Device), {
            executed.add(it)
            if (it == AssistantCommand.AdjustBrightness.Dim) failure else success
        }) { report = it }
        assertEquals(listOf(AssistantCommand.Page.LinuxWorkspace, AssistantCommand.AdjustBrightness.Dim), executed)
        assertEquals(
            listOf(
                SystemPlanStepReport(SystemProposal.Linux, SystemPlanStepStatus.Completed, "opened"),
                SystemPlanStepReport(SystemProposal.Dim, SystemPlanStepStatus.Failed, "permission required"),
                SystemPlanStepReport(SystemProposal.Device, SystemPlanStepStatus.Skipped),
            ),
            report,
        )
    }

    @Test fun cancellationReportsCompletedInterruptedAndSkippedStepsThenPropagates() = runBlocking {
        var report: List<SystemPlanStepReport>? = null
        try {
            runSystemPlan(listOf(SystemProposal.Linux, SystemProposal.Dim, SystemProposal.Device), {
                if (it == AssistantCommand.AdjustBrightness.Dim) throw CancellationException()
                AssistantActionResult("opened", true)
            }) { report = it }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertEquals(
                listOf(
                    SystemPlanStepReport(SystemProposal.Linux, SystemPlanStepStatus.Completed, "opened"),
                    SystemPlanStepReport(SystemProposal.Dim, SystemPlanStepStatus.Cancelled),
                    SystemPlanStepReport(SystemProposal.Device, SystemPlanStepStatus.Skipped),
                ),
                report,
            )
        }
    }

    @Test fun successfulPlanReportsEveryStepAsCompleted() = runBlocking {
        var report: List<SystemPlanStepReport>? = null
        runSystemPlan(listOf(SystemProposal.Linux, SystemProposal.Device), {
            AssistantActionResult("done", true)
        }) { report = it }
        assertEquals(
            listOf(
                SystemPlanStepReport(SystemProposal.Linux, SystemPlanStepStatus.Completed, "done"),
                SystemPlanStepReport(SystemProposal.Device, SystemPlanStepStatus.Completed, "done"),
            ),
            report,
        )
    }

    @Test fun thrownActionFailureReportsTheFailedAndSkippedStepsThenPropagates() = runBlocking {
        var report: List<SystemPlanStepReport>? = null
        try {
            runSystemPlan(listOf(SystemProposal.Linux, SystemProposal.Device), {
                throw IllegalStateException("executor unavailable")
            }) { report = it }
            fail("Executor failure must propagate")
        } catch (failure: IllegalStateException) {
            assertEquals("executor unavailable", failure.message)
            assertEquals(
                listOf(
                    SystemPlanStepReport(SystemProposal.Linux, SystemPlanStepStatus.Failed, "executor unavailable"),
                    SystemPlanStepReport(SystemProposal.Device, SystemPlanStepStatus.Skipped),
                ),
                report,
            )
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
