package dev.omalauncher.craka

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CommunityCouncilTest {
    private val lite = coreCatalog.first { it.id == DEFAULT_MODEL_ID }
    private val large = coreCatalog.first { it.id == "qwen3.5-4b" }
    private val primary = ModelSettings(model = large.id)
    private val remote = ModelSettings("http://192.168.1.10:8080/v1", "remote-model")

    @Test fun picksOnlyAnotherInstalledLocalModel() {
        assertEquals(lite, councilPartner(primary, listOf(large, lite)))
        assertNull(councilPartner(primary, listOf(large)))
        assertNull(councilPartner(remote, listOf(large, lite)))
    }

    @Test fun reviewerAndTesterUseSecondModelOnlyWhenSelected() {
        assertEquals(large.id, councilRoleModel(primary, lite, CoreRole.Architect))
        assertEquals(large.id, councilRoleModel(primary, lite, CoreRole.Developer))
        assertEquals(lite.id, councilRoleModel(primary, lite, CoreRole.Reviewer))
        assertEquals(lite.id, councilRoleModel(primary, lite, CoreRole.Tester))
        assertEquals(large.id, councilRoleModel(primary, null, CoreRole.Reviewer))
        assertEquals(remote.model, councilRoleModel(remote, lite, CoreRole.Tester))
    }

    @Test fun existingRepliesCannotBeSentToRemoteByResuming() {
        val history = listOf(CoreEvent(CoreRole.Architect, lite.id, "Prior draft"))
        assertTrue(councilMayResume(false, emptyList()))
        assertFalse(councilMayResume(false, history))
        assertTrue(councilMayResume(true, history))
    }

    @Test fun checkpointsRecordTheActualModelAndResumeSkipsCompletedRoles() = runBlocking {
        val initial = newCouncilTask("Draft a test plan").copy(
            events = listOf(CoreEvent(CoreRole.Architect, large.id, "Plan")),
        )
        val used = mutableListOf<String>()
        val checkpoints = mutableListOf<CoreTask>()
        runLocalCouncil(initial, { councilRoleModel(primary, lite, it) }, emptyList(),
            { model, _, data ->
                used += model
                assertTrue(data.contains("Plan"))
                "Draft"
            },
            { checkpoints += it },
        )
        assertEquals(listOf(large.id, lite.id, lite.id), used)
        assertEquals(listOf(large.id, large.id, lite.id, lite.id), checkpoints.last().events.map { it.model })
        assertEquals("done", checkpoints.last().state)
    }
}
