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
