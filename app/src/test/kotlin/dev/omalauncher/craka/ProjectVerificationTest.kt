package dev.omalauncher.craka

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ProjectVerificationTest {
    private val plan = projectVerificationPlan(ProjectCheck.Python, gitProject = true)
    private val run = ProjectVerification("demo", "Verify changed tests", plan)

    @Test fun resumesOnlyUnfinishedChecksAndPreservesExitStatus() = runBlocking {
        var saved: ProjectVerification? = null
        val attempted = mutableListOf<ProjectCheck>()
        val interrupted = runCatching {
            runProjectVerification(run, { saved = it; true }, { check ->
                attempted.add(check)
                if (check == ProjectCheck.Python) throw CancellationException()
                ProjectCheckResult(check, 1, "untrusted output")
            })
        }
        assertTrue(interrupted.exceptionOrNull() is CancellationException)
        val state = requireNotNull(saved)
        assertEquals(VerificationStage.Paused, state.stage)
        assertEquals(listOf(VerificationOutcome(ProjectCheck.GitDiff, 1)), state.outcomes)
        assertFalse(requireNotNull(state.encode()).contains("untrusted output"))
        val restored = requireNotNull(ProjectVerification.decode(requireNotNull(state.encode())))
        val complete = runProjectVerification(restored, { saved = it; true }, { check ->
            attempted.add(check)
            ProjectCheckResult(check, null, "")
        })
        assertEquals(listOf(ProjectCheck.GitDiff, ProjectCheck.Python, ProjectCheck.Python), attempted)
        assertEquals(VerificationStage.Complete, complete.stage)
        assertEquals(listOf(1, null), complete.outcomes.map { it.exitCode })
        assertEquals(complete, saved)
    }

    @Test fun refusesToRunIfCheckpointCannotBeSaved() = runBlocking {
        val result = runCatching { runProjectVerification(run, { false }, { error("Executed a check without a checkpoint") }) }
        assertTrue(result.exceptionOrNull() is VerificationWriteFailed)
    }

    @Test fun convertsAnInterruptedProcessToPausedAndRejectsMismatchedResults() {
        val running = run.copy(stage = VerificationStage.Running)
        assertEquals(run, ProjectVerification.decode(requireNotNull(running.encode())))
        assertNull(run.copy(outcomes = listOf(VerificationOutcome(ProjectCheck.Python, 0))).encode())
        assertNull(run.copy(stage = VerificationStage.Complete).encode())
        assertEquals(listOf(ProjectCheck.Python), projectVerificationPlan(ProjectCheck.Python, gitProject = false))
        assertNull(run.copy(project = "../outside").encode())
    }
}
