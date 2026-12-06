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

    @Test fun rejectsUnsafeOrMalformedCheckpoints() {
        assertNull(running.copy(project = "../demo").encode())
        assertNull(running.copy(task = "password=not-for-storage").encode())
        assertNull(running.copy(exitCode = 0).encode())
        assertNull(ProjectCheckpoint.decode("{}"))
        assertNull(ProjectCheckpoint.decode(requireNotNull(running.encode()).replace("Python", "Shell")))
    }
}
