package dev.omalauncher.craka

import dev.omalauncher.terminal.TerminalCompletion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal suspend fun runRepairRecheck(
    expected: ProjectQueueItem,
    completion: TerminalCompletion,
    ready: () -> Boolean,
    transition: suspend (ProjectQueueItem, TerminalCompletion) -> ProjectQueue?,
    execute: suspend (ProjectQueueItem) -> ProjectCheckResult,
    finish: suspend (ProjectQueueItem, Int?, Boolean) -> ProjectQueue?,
    continueApprovedChecks: suspend (List<ProjectQueueItem>) -> Unit = {},
): Boolean {
    var running: ProjectQueueItem? = null
    var transitioned = false
    var interrupted = true
    var exitCode: Int? = null
    var persisted: ProjectQueue? = null
    try {
        withContext(NonCancellable) {
            val state = transition(expected, if (ready()) completion else TerminalCompletion.Unavailable)
            transitioned = state != null
            running = state?.items?.firstOrNull {
                it.id == expected.id && it.stage == ProjectQueueStage.Running &&
                    it.attempts == expected.attempts + 1 && it.owner == expected.owner
            }
        }
        val item = running ?: return transitioned
        currentCoroutineContext().ensureActive()
        if (!ready()) return false
        val result = execute(item)
        check(result.check == item.check)
        exitCode = result.exitCode
        interrupted = false
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        interrupted = false
    } finally {
        running?.let { item ->
            withContext(NonCancellable) {
                persisted = finish(item, exitCode, interrupted)
            }
        }
    }
    val saved = persisted ?: return false
    val item = running ?: return false
    if (exitCode == 0) {
        val remaining = saved.approvedChecksAfterRepair(item)
        if (remaining.isNotEmpty()) continueApprovedChecks(remaining)
    }
    return true
}
