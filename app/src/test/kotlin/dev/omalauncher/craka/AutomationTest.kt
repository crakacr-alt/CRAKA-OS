package dev.omalauncher.craka

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AutomationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun projectIsAnExplicitChildAndCannotReplaceExistingFiles() {
        val home = folder.newFolder()
        assertFalse(validProjectName("../elsewhere"))
        assertFalse(validProjectName(".git"))
        val path = projectDirectory(home, "Новый проект", create = true)
        assertEquals(path, projectDirectories(home).single())
        assertThrows(IllegalStateException::class.java) { projectDirectory(home, path.name, create = true) }
    }

    @Test
    fun openCodeV2SelectsTheLocalModelThroughConfiguration() {
        val directory = "/root/Projects/hello 'world'"
        val command = localOpenCodeCommand(ModelSettings(), directory, "Create a README", null)
        assertTrue(command.startsWith("cd -- '"))
        assertTrue(command.contains("exec opencode --standalone --prompt"))
        assertFalse(command.contains("opencode --model"))
        assertTrue(command.contains("\"model\":\"craka/qwen2.5-coder-1.5b\""))
        assertTrue(command.contains("provider.use"))
    }

    @Test
    fun cloudUsesFinishedTextAndRejectsAnIncompletePlan() {
        val reply = JSONObject("""{"status":"completed","output":[{"type":"reasoning"},{"type":"message","content":[{"type":"output_text","text":"Add a README."}]}]}""")
        assertEquals("Add a README.", responsePlanText(reply))
        assertThrows(java.io.IOException::class.java) { responsePlanText(reply.put("status", "incomplete")) }
    }

    @Test
    fun modelOutputOnlySelectsKnownContainerTemplates() {
        val draft = parseInfrastructurePlan(InfrastructureKind.Docker, """{"name":"demo","template":"python"}""")
        val arguments = infrastructureCreate(InfrastructureKind.Docker, draft)
        assertEquals("docker", arguments.first())
        assertTrue("python:3.13-slim" in arguments)
        assertFalse("--privileged" in arguments)
        assertThrows(IllegalArgumentException::class.java) {
            parseInfrastructurePlan(InfrastructureKind.Docker, """{"name":"demo","template":"python","command":"other"}""")
        }
    }

    @Test
    fun vmUsesFixedIsoDirectoryAndValidatesResources() {
        val draft = parseInfrastructurePlan(InfrastructureKind.Vm,
            """{"name":"dev","iso":"ubuntu.iso","memory":2048,"cpu":2,"disk":24}""")
        val arguments = infrastructureCreate(InfrastructureKind.Vm, draft)
        assertTrue("/var/lib/libvirt/images/ubuntu.iso" in arguments)
        assertTrue("pool=default,size=24,format=qcow2" in arguments)
        assertThrows(IllegalArgumentException::class.java) {
            infrastructureCreate(InfrastructureKind.Vm, draft.copy(iso = "../other.iso"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            infrastructurePower(InfrastructureKind.Docker, "name;other", true)
        }
    }

    @Test
    fun receivesOnlyResourceNamesAndStatusRows() {
        val rows = parseInfrastructureResources(InfrastructureKind.Docker, "dev-web\tUp 8 minutes\nbad value\n")
        assertEquals(listOf(InfraResource("dev-web", "Up 8 minutes")), rows)
    }
}
