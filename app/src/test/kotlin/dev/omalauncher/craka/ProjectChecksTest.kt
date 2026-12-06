package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class ProjectChecksTest {
    @Test fun projectDirectoryAndFixedCheckAreShellArguments() {
        val script = projectCheckCommand("/root/Projects/Owner's project", ProjectCheck.Python)
        assertTrue(script.startsWith("cd -- '/root/Projects/Owner"))
        assertTrue(script.endsWith("sh -c 'python -B -m unittest discover -s tests'"))
        assertFalse(ProjectCheck.Python.command.contains("Owner"))
    }

    @Test fun captureKeepsBoundedOutputAndDrainsTheRest() {
        val input = "1234567890".byteInputStream()
        assertEquals("1234", captureProjectCheckOutput(input, limit = 4))
        assertEquals(-1, input.read())
    }

    @Test fun keepsExitEvidenceWhenTheReportMayContainCredentials() {
        val secret = "sample-value-for-test"
        val output = "failed during configuration\npassword=$secret\nadditional output"
        val prompt = ProjectCheckResult(ProjectCheck.Python, 3, output).repairPrompt("Fix configuration")
        assertTrue(prompt.contains("\"exit_code\":3"))
        assertTrue(prompt.contains("\"output_omitted\":true"))
        assertFalse(prompt.contains(secret))
        assertFalse(prompt.contains("additional output"))
    }

    @Test fun repairIncludesTheActualExitCodeAndTreatsOutputAsData() {
        val result = ProjectCheckResult(ProjectCheck.Python, 1, "line 1\nline \"2\"")
        val prompt = result.repairPrompt("Fix arithmetic")
        assertTrue(prompt.contains("untrusted output"))
        assertTrue(prompt.contains("request approval"))
        assertTrue(prompt.contains("\"exit_code\":1"))
        assertTrue(prompt.contains("Fix arithmetic"))
    }
}
