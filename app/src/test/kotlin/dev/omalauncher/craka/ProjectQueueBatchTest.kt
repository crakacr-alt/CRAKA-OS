package dev.omalauncher.craka

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProjectQueueBatchTest {
    private val owner = "11111111-1111-1111-1111-111111111111"

    private class Fixture {
        var queue = requireNotNull(ProjectQueue().enqueue("demo", "First", ProjectCheck.Python))
            .enqueue("demo", "Second", ProjectCheck.GitDiff)!!
        val executed = mutableListOf<String>()
        val reported = mutableListOf<String>()
        val owner = "11111111-1111-1111-1111-111111111111"
        var storageFails = false

        suspend fun run(planned: List<ProjectQueueItem> = queue.batchPlan(),
            ready: (ProjectQueueItem) -> Boolean = { true },
            result: (ProjectQueueItem) -> Int? = { 0 }): ProjectQueueBatchResult =
            runProjectQueueBatch(planned, ready,
                claim = { expected -> queue.claimExpected(expected, owner)?.also { queue = it } },
                finish = { item, code, interrupted ->
                    if (storageFails) null
                    else queue.finish(item.id, owner, item.attempts, code, interrupted)?.also { queue = it }
                },
                execute = { item ->
                    executed.add(item.task)
                    ProjectCheckResult(item.check, result(item), "")
                },
                onState = {},
                onReport = { item, _ -> reported.add(item.task) },
            )
    }

    @Test fun batchRunsOnlyApprovedSnapshotInOrder() = runBlocking {
        val f = Fixture()
        val snapshot = f.queue.batchPlan()
        f.queue = requireNotNull(f.queue.enqueue("demo", "Later", ProjectCheck.Python))
        assertEquals(ProjectQueueBatchResult.Complete, f.run(snapshot))
        assertEquals(listOf("First", "Second"), f.executed)
        assertEquals(f.executed, f.reported)
        assertEquals(ProjectQueueStage.Queued, f.queue.items.last().stage)
    }

    @Test fun stopsAtFailureOrTimeout() = runBlocking {
        for (code in listOf(7, null)) {
            val f = Fixture()
            assertEquals(ProjectQueueBatchResult.CheckFailed, f.run { code })
            assertEquals(listOf("First"), f.executed)
            assertEquals(ProjectQueueStage.Failed, f.queue.items.first().stage)
            assertEquals(ProjectQueueStage.Queued, f.queue.items.last().stage)
        }
    }

    @Test fun cancellationPersistsInterruptionAndStops() = runBlocking {
        val f = Fixture()
        try {
            f.run { throw CancellationException("test") }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            assertEquals(ProjectQueueStage.Interrupted, f.queue.items.first().stage)
            assertEquals(listOf("First"), f.executed)
            assertTrue(f.reported.isEmpty())
        }
    }

    @Test fun failedPersistenceAndChangedSnapshotStopExecution() = runBlocking {
        val f = Fixture()
        f.storageFails = true
        assertEquals(ProjectQueueBatchResult.Unavailable, f.run())
        assertEquals(listOf("First"), f.executed)
        assertTrue(f.reported.isEmpty())
        val changed = Fixture()
        val snapshot = changed.queue.batchPlan()
        changed.queue = requireNotNull(changed.queue.remove(snapshot.first().id))
        assertEquals(ProjectQueueBatchResult.Unavailable, changed.run(snapshot))
        assertTrue(changed.executed.isEmpty())
    }

    @Test fun pendingRepairBlocksBatchAndMissingProjectStops() = runBlocking {
        val f = Fixture()
        val id = f.queue.items.first().id
        val active = requireNotNull(f.queue.claim(id, owner))
        val failed = requireNotNull(active.finish(id, owner, 1, 1, false))
        assertTrue(requireNotNull(failed.requestRepair(id, 1)).batchPlan().isEmpty())
        assertEquals(ProjectQueueBatchResult.Unavailable, f.run(ready = { it.task == "First" }))
        assertEquals(listOf("First"), f.executed)
    }
}
