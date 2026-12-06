package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class ProjectQueueTest {
    private val owner = "11111111-1111-1111-1111-111111111111"
    private val other = "22222222-2222-2222-2222-222222222222"

    @Test fun fifoAndSingleActiveCheck() {
        val queue = requireNotNull(ProjectQueue().enqueue("demo", "First", ProjectCheck.Python))
            .enqueue("demo", "Second", ProjectCheck.GitDiff)!!
        val first = queue.items[0].id
        val second = queue.items[1].id
        assertNull(queue.claim(second, owner))
        val claimed = requireNotNull(queue.claim(first, owner))
        assertEquals(1, claimed.items[0].attempts)
        assertNull(claimed.claim(second, owner))
        assertNull(claimed.remove(first))
        assertNull(claimed.finish(first, other, 1, 0, false))
        assertNull(claimed.finish(first, owner, 2, 0, false))
        val done = requireNotNull(claimed.finish(first, owner, 1, 0, false))
        assertEquals(ProjectQueueStage.Passed, done.items[0].stage)
        assertNotNull(done.claim(second, owner))
    }

    @Test fun recoveryAndRetryAreExplicitAndBounded() {
        var queue = requireNotNull(ProjectQueue().enqueue("demo", "Fix", ProjectCheck.Python))
        val id = queue.items.single().id
        repeat(PROJECT_QUEUE_ATTEMPTS) { attempt ->
            queue = requireNotNull(queue.claim(id, owner))
            assertEquals(queue, queue.recover(owner))
            queue = requireNotNull(ProjectQueue.decode(requireNotNull(queue.encode()))).recover(other)
            assertEquals(ProjectQueueStage.Interrupted, queue.items.single().stage)
            assertNull(queue.claim(id, other))
            assertNull(queue.items.single().exitCode)
            if (attempt + 1 < PROJECT_QUEUE_ATTEMPTS) queue = requireNotNull(queue.retry(id))
        }
        assertNull(queue.retry(id))
        assertNotNull(queue.remove(id))
    }

    @Test fun checkHistorySurvivesProcessLossAndRetry() {
        var queue = requireNotNull(ProjectQueue().enqueue("demo", "Fix", ProjectCheck.Python))
        val id = queue.items.single().id
        queue = requireNotNull(queue.claim(id, owner))
        queue = requireNotNull(queue.finish(id, owner, 1, 7, false))
        queue = requireNotNull(queue.retry(id)?.claim(id, owner))
        queue = requireNotNull(ProjectQueue.decode(requireNotNull(queue.encode()))).recover(other)
        queue = requireNotNull(queue.retry(id)?.claim(id, other))
        queue = requireNotNull(queue.finish(id, other, 3, 0, false))
        assertEquals(listOf(
            ProjectQueueAttempt(1, 7, interrupted = false),
            ProjectQueueAttempt(2, null, interrupted = true),
            ProjectQueueAttempt(3, 0, interrupted = false),
        ), queue.items.single().attemptHistory)
        assertEquals(queue, ProjectQueue.decode(requireNotNull(queue.encode())))
    }

    @Test fun validatesInputAndDoesNotSaveOutput() {
        assertNull(ProjectQueue().enqueue("../demo", "Fix", ProjectCheck.Python))
        assertNull(ProjectQueue().enqueue("demo", "password=not-for-storage", ProjectCheck.Python))
        assertNull(ProjectQueue().enqueue("demo", "", ProjectCheck.Python))
        val q = requireNotNull(ProjectQueue().enqueue("demo", "Fix", ProjectCheck.Python))
        assertNull(q.enqueue("demo", "Fix", ProjectCheck.Python))
        val id = q.items.single().id
        val claimed = requireNotNull(q.claim(id, owner))
        val failed = requireNotNull(claimed.finish(id, owner, 1, 7, false))
        assertEquals(7, failed.items.single().exitCode)
        assertEquals(failed, ProjectQueue.decode(requireNotNull(failed.encode())))
        assertFalse(requireNotNull(failed.encode()).contains("output"))
        assertNull(ProjectQueue.decode("{}"))
    }

    @Test fun failedQueueAttemptCanRequestRepairButCannotClaimSuccess() {
        val q = requireNotNull(ProjectQueue().enqueue("demo", "Fix", ProjectCheck.Python))
        val id = q.items.single().id
        val active = requireNotNull(q.claim(id, owner))
        assertNull(active.requestRepair(id, 1))
        val failed = requireNotNull(active.finish(id, owner, 1, 7, false))
        assertNull(failed.requestRepair(id, 2))
        val requested = requireNotNull(failed.requestRepair(id, 1))
        val item = requested.items.single()
        assertEquals(ProjectQueueStage.RepairRequested, item.stage)
        assertEquals(7, item.exitCode)
        assertNull(requested.requestRepair(id, 1))
        assertNull(requested.claim(id, owner))
        assertNull(requested.finish(id, owner, 1, 0, false))
        assertNull(requested.enqueue("demo", "Fix", ProjectCheck.Python))
        assertEquals(requested, ProjectQueue.decode(requireNotNull(requested.encode())))
        assertEquals(requested, requested.recover(other))
        val prompt = requireNotNull(item.repairPrompt())
        assertTrue(prompt.contains("historical"))
        assertTrue(prompt.contains("request approval"))
        assertTrue(prompt.contains("fresh queue check"))
        assertFalse(prompt.contains("stale-output"))
        assertTrue(requireNotNull(item.repairPrompt(ProjectCheckResult(ProjectCheck.Python, 7, "fresh-output"))).contains("fresh-output"))
        assertFalse(requireNotNull(item.repairPrompt(ProjectCheckResult(ProjectCheck.GitDiff, 7, "stale-output"))).contains("stale-output"))
        val requeued = requireNotNull(requested.retry(id))
        assertNull(requeued.items.single().exitCode)
        val recheck = requireNotNull(requeued.claim(id, owner))
        assertEquals(2, recheck.items.single().attempts)
        assertEquals(ProjectQueueStage.Passed,
            requireNotNull(recheck.finish(id, owner, 2, 0, false)).items.single().stage)
    }

    @Test fun noRepairAfterSuccessTimeoutOrAttemptLimit() {
        var q = requireNotNull(ProjectQueue().enqueue("demo", "Fix", ProjectCheck.Python))
        val id = q.items.single().id
        val active = requireNotNull(q.claim(id, owner))
        assertNull(requireNotNull(active.finish(id, owner, 1, 0, false)).requestRepair(id, 1))
        assertNull(requireNotNull(active.finish(id, owner, 1, null, false)).requestRepair(id, 1))
        repeat(PROJECT_QUEUE_ATTEMPTS) { index ->
            q = requireNotNull(q.claim(id, owner))
            q = requireNotNull(q.finish(id, owner, index + 1, 1, false))
            if (index + 1 < PROJECT_QUEUE_ATTEMPTS) q = requireNotNull(q.retry(id))
        }
        assertNull(q.requestRepair(id, PROJECT_QUEUE_ATTEMPTS))
    }

    @Test fun queueCapacityAndTimeout() {
        var q = ProjectQueue()
        repeat(PROJECT_QUEUE_LIMIT) { index ->
            q = requireNotNull(q.enqueue("demo", "Task $index", ProjectCheck.Python))
        }
        assertNull(q.enqueue("demo", "Overflow", ProjectCheck.Python))
        val id = q.items.first().id
        val running = requireNotNull(q.claim(id, owner))
        val timeout = requireNotNull(running.finish(id, owner, 1, null, false))
        assertEquals(ProjectQueueStage.Failed, timeout.items.first().stage)
        assertNull(timeout.items.first().exitCode)
        assertEquals(id, requireNotNull(timeout.retry(id)).items.last().id)
    }
}
