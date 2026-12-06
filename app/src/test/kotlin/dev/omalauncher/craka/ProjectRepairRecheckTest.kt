package dev.omalauncher.craka

import dev.omalauncher.terminal.TerminalCompletion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProjectRepairRecheckTest {
    private val owner = "11111111-1111-1111-1111-111111111111"
    private val other = "22222222-2222-2222-2222-222222222222"

    private inner class Fixture(approvedPlan: Boolean = false) {
        var queue = if (approvedPlan) {
            val plan = LocalProjectPlan("demo", "Fix",
                ProjectInventory(emptyList(), listOf(ProjectCheck.Python, ProjectCheck.GitDiff)), emptyList())
            requireNotNull(ProjectQueue().enqueueApprovedPlan(plan))
                .enqueue("unrelated", "Other", ProjectCheck.GitDiff)!!
        } else {
            requireNotNull(ProjectQueue().enqueue("demo", "Fix", ProjectCheck.Python))
                .enqueue("demo", "Other", ProjectCheck.GitDiff)!!
        }
        val id = queue.items.first().id
        val expected: ProjectQueueItem
        var checks = 0

        init {
            queue = requireNotNull(queue.claim(id, owner))
            queue = requireNotNull(queue.finish(id, owner, 1, 7, false))
            queue = requireNotNull(queue.beginAutoRepair(queue.items.first(), owner))
            expected = queue.items.first()
        }

        suspend fun run(
            outcome: TerminalCompletion,
            ready: () -> Boolean = { true },
            continueApprovedChecks: suspend (List<ProjectQueueItem>) -> Unit = {},
            result: (ProjectQueueItem) -> Int? = { 0 },
        ): Boolean = runRepairRecheck(
            expected, outcome, ready,
            transition = { item, completion ->
                queue.completeAutoRepair(item, owner, completion)?.also { queue = it }
            },
            execute = { item ->
                checks++
                ProjectCheckResult(item.check, result(item), "")
            },
            finish = { item, code, interrupted ->
                queue.finish(item.id, owner, item.attempts, code, interrupted)?.also { queue = it }
            },
            continueApprovedChecks = continueApprovedChecks,
        )
    }

    @Test fun passedRecheckContinuesOnlyThePersistedApprovedChecks() = runBlocking {
        val f = Fixture(approvedPlan = true)
        f.queue = requireNotNull(ProjectQueue.decode(requireNotNull(f.queue.encode())))
        val continued = mutableListOf<ProjectQueueItem>()
        assertTrue(f.run(TerminalCompletion.Exited(0), continueApprovedChecks = {
            assertEquals(ProjectQueueStage.Passed, f.queue.items.first().stage)
            continued.addAll(it)
        }))
        assertEquals(listOf(f.queue.items[1]), continued)
        assertEquals("unrelated", f.queue.items.last().project)
        assertFalse(f.run(TerminalCompletion.Exited(0), continueApprovedChecks = { continued.addAll(it) }))
        assertEquals(1, continued.size)
    }

    @Test fun manualAndFailedRechecksDoNotStartAnotherCheck() = runBlocking {
        assertTrue(Fixture().run(TerminalCompletion.Exited(0), continueApprovedChecks = { fail("Unexpected check") }))
        assertTrue(Fixture(approvedPlan = true).run(TerminalCompletion.Exited(0),
            continueApprovedChecks = { fail("Unexpected check") }, result = { 2 }))
    }

    @Test fun zeroExitRunsOriginalCheckExactlyOnce() = runBlocking {
        val f = Fixture()
        assertTrue(f.run(TerminalCompletion.Exited(0)) {
            assertEquals(f.id, it.id)
            assertEquals(ProjectCheck.Python, it.check)
            assertEquals(2, it.attempts)
            assertEquals(ProjectQueueStage.Running, it.stage)
            0
        })
        assertEquals(ProjectQueueStage.Passed, f.queue.items.first().stage)
        assertEquals(ProjectQueueStage.Queued, f.queue.items.last().stage)
        assertFalse(f.run(TerminalCompletion.Exited(0)))
        assertEquals(1, f.checks)
    }

    @Test fun editorExitZeroIsNotPassingTest() = runBlocking {
        val f = Fixture()
        assertTrue(f.run(TerminalCompletion.Exited(0)) { 8 })
        assertEquals(ProjectQueueStage.Failed, f.queue.items.first().stage)
        assertEquals(8, f.queue.items.first().exitCode)
    }

    @Test fun closeFailureUnavailableAndLostLinuxNeverRunCheck() = runBlocking {
        for (outcome in listOf(TerminalCompletion.Closed, TerminalCompletion.Unavailable, TerminalCompletion.Exited(1))) {
            val f = Fixture()
            assertTrue(f.run(outcome))
            assertEquals(ProjectQueueStage.Interrupted, f.queue.items.first().stage)
            assertEquals(1, f.queue.items.first().attempts)
            assertEquals(0, f.checks)
        }
        val f = Fixture()
        assertTrue(f.run(TerminalCompletion.Exited(0), ready = { false }))
        assertEquals(ProjectQueueStage.Interrupted, f.queue.items.first().stage)
        assertEquals(0, f.checks)
    }

    @Test fun activeRepairIsExclusiveAndRecoversWithoutExecution() {
        val f = Fixture()
        assertTrue(f.queue.batchPlan().isEmpty())
        assertNull(f.queue.claim(f.queue.items.last().id, owner))
        assertNull(f.queue.remove(f.id))
        assertNull(f.queue.retry(f.id))
        assertNull(f.queue.completeAutoRepair(f.expected, other, TerminalCompletion.Exited(0)))
        val restored = requireNotNull(ProjectQueue.decode(requireNotNull(f.queue.encode()))).recover(other)
        assertEquals(ProjectQueueStage.Interrupted, restored.items.first().stage)
        assertNull(restored.items.first().exitCode)
        assertNull(restored.completeAutoRepair(f.expected, owner, TerminalCompletion.Exited(0)))
    }

    @Test fun cancelPersistsInterruptedRecheck() = runBlocking {
        val f = Fixture()
        try {
            f.run(TerminalCompletion.Exited(0)) { throw CancellationException("test") }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertEquals(ProjectQueueStage.Interrupted, f.queue.items.first().stage)
            assertEquals(2, f.queue.items.first().attempts)
            assertEquals(1, f.checks)
        }
    }

    @Test fun retryBudgetIsSharedWithManualChecks() = runBlocking {
        val f = Fixture()
        assertTrue(f.run(TerminalCompletion.Exited(0)) { 2 })
        val second = f.queue.items.first()
        f.queue = requireNotNull(f.queue.beginAutoRepair(second, owner))
        val next = requireNotNull(f.queue.completeAutoRepair(f.queue.items.first(), owner, TerminalCompletion.Exited(0)))
        val exhausted = requireNotNull(next.finish(f.id, owner, 3, 5, false))
        assertNull(exhausted.beginAutoRepair(exhausted.items.first(), owner))
        assertNull(exhausted.retry(f.id))
    }
}
