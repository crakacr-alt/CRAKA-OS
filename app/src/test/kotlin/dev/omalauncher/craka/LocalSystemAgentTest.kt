package dev.omalauncher.craka

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalSystemAgentTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun strictParserRejectsUnknownToolsAndExtraFields() {
        assertNull(parseLocalAgentDecision("""{"tool":"shell","argument":"id"}"""))
        assertNull(parseLocalAgentDecision("""{"tool":"device","argument":"","extra":true}"""))
        assertEquals(LocalAgentDecision(LocalAgentTool.Device, ""), parseLocalAgentDecision("""{"tool":"device","argument":""}"""))
    }

    @Test fun explicitPrefix() {
        assertEquals("create widget", localAgentRequest("/agent create widget"))
        assertEquals("create widget", localAgentRequest("create widget"))
        assertEquals("создай виджет часов", localAgentRequest("создай виджет часов"))
        assertNull(localAgentRequest("how to create widget"))
    }

    @Test fun newDraftNeverOverwritesOrInstalls() {
        val home = folder.newFolder()
        val source = """widget "Test" { Text { text: "hello" } }"""
        val a = createAgentOwlDraft(home, source)
        val b = createAgentOwlDraft(home, source)
        assertNotEquals(a, b)
        assertEquals(2, projectDirectories(home).size)
        assertTrue(projectDirectories(home).all { java.io.File(it, "draft.owl").readText() == source })
        assertFalse(java.io.File(home, ".config").exists())
    }

    @Test fun projectReadRejectsTraversalAndHiddenFiles() {
        val home = folder.newFolder()
        val project = projectDirectory(home, "demo", create = true)
        java.io.File(project, "main.kt").writeText("fun main() = Unit")
        assertEquals("fun main() = Unit", readAgentProjectSource(home, "demo/main.kt"))
        assertTrue(runCatching { readAgentProjectSource(home, "demo/../main.kt") }.isFailure)
        assertTrue(runCatching { readAgentProjectSource(home, "demo/.env") }.isFailure)
    }

    @Test fun invalidOwlNeverCreatesProject() {
        val home = folder.newFolder()
        assertTrue(runCatching { createAgentOwlDraft(home, "widget \"bad\" {") }.isFailure)
        assertTrue(projectDirectories(home).isEmpty())
    }

    @Test fun loopStopsRepeatedTool() = runBlocking {
        var calls = 0
        val result = runLocalAgentLoop("status", { _, _ -> LocalAgentDecision(LocalAgentTool.Device, "") },
            { calls++; "real status" })
        assertEquals(1, calls)
        assertTrue(result.contains("real status"))
    }

    @Test fun loopFeedsObservationBack() = runBlocking {
        val result = runLocalAgentLoop("status", { observed, _ ->
            if (observed.isEmpty()) LocalAgentDecision(LocalAgentTool.Device, "")
            else LocalAgentDecision(LocalAgentTool.Finish, "done")
        }, { "actual reading" })
        assertTrue(result.contains("actual reading"))
        assertTrue(result.contains("done"))
    }
}
