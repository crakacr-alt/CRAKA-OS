package dev.omalauncher.craka

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal enum class ProjectQueueBatchResult { Complete, CheckFailed, Unavailable }

internal suspend fun runProjectQueueBatch(
    planned: List<ProjectQueueItem>,
    ready: (ProjectQueueItem) -> Boolean,
    claim: suspend (ProjectQueueItem) -> ProjectQueue?,
    finish: suspend (ProjectQueueItem, Int?, Boolean) -> ProjectQueue?,
    execute: suspend (ProjectQueueItem) -> ProjectCheckResult,
    onState: (ProjectQueue) -> Unit,
    onReport: (ProjectQueueItem, ProjectCheckResult) -> Unit,
): ProjectQueueBatchResult {
    if (planned.isEmpty() || planned.size > PROJECT_QUEUE_LIMIT ||
        planned.any { it.stage != ProjectQueueStage.Queued || !it.valid() } ||
        planned.map { it.id }.toSet().size != planned.size) return ProjectQueueBatchResult.Unavailable

    for (expected in planned) {
        currentCoroutineContext().ensureActive()
        if (!ready(expected)) return ProjectQueueBatchResult.Unavailable
        var claimed: ProjectQueueItem? = null
        var result: ProjectCheckResult? = null
        var interrupted = true
        var saved: ProjectQueue? = null
        var failedToExecute = false
        try {
            withContext(NonCancellable) {
                val state = claim(expected)
                if (state != null) {
                    claimed = state.items.firstOrNull {
                        it.id == expected.id && it.stage == ProjectQueueStage.Running &&
                            it.attempts == expected.attempts + 1
                    }
                    onState(state)
                }
            }
            val item = claimed ?: return ProjectQueueBatchResult.Unavailable
            currentCoroutineContext().ensureActive()
            if (!ready(item)) return ProjectQueueBatchResult.Unavailable
            val completed = execute(item)
            check(completed.check == item.check)
            result = completed
            interrupted = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            result = null
            failedToExecute = true
            interrupted = false
        } finally {
            claimed?.let { item ->
                withContext(NonCancellable) {
                    saved = finish(item, result?.exitCode, interrupted)
                    saved?.let(onState)
                }
            }
        }
        val completed = result
        val attempt = claimed
        if (saved == null || failedToExecute || attempt == null || completed == null)
            return ProjectQueueBatchResult.Unavailable
        onReport(attempt, completed)
        if (completed.exitCode != 0) return ProjectQueueBatchResult.CheckFailed
    }
    return ProjectQueueBatchResult.Complete
}
