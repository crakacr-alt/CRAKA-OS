package dev.omalauncher.craka

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectCheckpointTest {
    private val running = ProjectCheckpoint("demo", "Fix addition", ProjectCheck.Python, ProjectCheckpointStage.Running)

    @Test fun interruptedRunCannotResumeAsActiveOrSuccessful() {
        assertEquals(running.copy(stage = ProjectCheckpointStage.Interrupted),
            ProjectCheckpoint.decode(requireNotNull(running.encode())))
    }

    @Test fun finishedCheckPreservesActualExitCodeButNotOutput() {
        val result = running.copy(stage = ProjectCheckpointStage.Finished, exitCode = 1)
        assertEquals(result, ProjectCheckpoint.decode(requireNotNull(result.encode())))
        val timedOut = result.copy(exitCode = null)
        assertEquals(timedOut, ProjectCheckpoint.decode(requireNotNull(timedOut.encode())))
    }

    @Test fun repairRequestPreservesHistoricalFailureAndRequiresFreshCheck() {
        val failedCheck = running.copy(stage = ProjectCheckpointStage.Finished, exitCode = 1)
        val requested = requireNotNull(failedCheck.requestRepair())
        assertEquals(ProjectCheckpointStage.RepairRequested, requested.stage)
        assertEquals(1, requested.exitCode)
        assertEquals(requested, ProjectCheckpoint.decode(requireNotNull(requested.encode())))
        assertNull(requested.requestRepair())
        assertNull(requested.copy(exitCode = 0).encode())
        assertNull(requested.copy(exitCode = null).encode())
        assertNull(requested.copy(task = "").encode())
    }

    @Test fun repairRequestRejectsNonFailureAndInvalidTasks() {
        assertNull(running.requestRepair())
        assertNull(running.copy(stage = ProjectCheckpointStage.Interrupted).requestRepair())
        assertNull(running.copy(stage = ProjectCheckpointStage.Finished, exitCode = 0).requestRepair())
        assertNull(running.copy(stage = ProjectCheckpointStage.Finished).requestRepair())
        assertNull(running.copy(stage = ProjectCheckpointStage.Finished, exitCode = 1, task = "password=not-for-storage").requestRepair())
    }

    @Test fun rejectsUnsafeOrMalformedCheckpoints() {
        assertNull(running.copy(project = "../demo").encode())
        assertNull(running.copy(task = "password=not-for-storage").encode())
        assertNull(running.copy(exitCode = 0).encode())
        assertNull(ProjectCheckpoint.decode("{}"))
        assertNull(ProjectCheckpoint.decode(requireNotNull(running.encode()).replace("Python", "Shell")))
    }
}
