package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalProjectPlanTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun routesTheBilingualRecentProjectScenarioFromAnAssistantRequest() {
        assertTrue(assistantRecentProjectCheck("Сенко, открой мой последний проект, проверь ошибки и запусти тесты"))
        assertTrue(assistantRecentProjectCheck("Senko, open my most recent Python project and run tests"))
        assertFalse(assistantRecentProjectCheck("Найди мой последний Python-проект"))
        assertFalse(assistantRecentProjectCheck("How can I check my last project?"))
    }

    @Test fun usesOnlyAnExistingProjectWithEvidenceOrAnUnambiguousChoice() {
        val owner = "11111111-1111-1111-1111-111111111111"
        val queued = requireNotNull(ProjectQueue().enqueue("alpha", "Check A", ProjectCheck.GitDiff))
        val id = queued.items.single().id
        val completed = requireNotNull(queued.claim(id, owner)?.finish(id, owner, 1, 0, false))
        val queue = requireNotNull(completed.enqueue("beta", "Check B", ProjectCheck.Python))
        assertEquals("alpha", recentAssistantProject(listOf("alpha", "beta"), queue))
        assertNull(recentAssistantProject(listOf("beta", "gamma"), queue))
        assertEquals("beta", recentAssistantProject(listOf("beta"), queue))
        assertNull(recentAssistantProject(emptyList(), queue))
    }

    @Test fun inventoriesOnlySupportedMetadataAndSuggestsFixedChecks() {
        val project = projectDirectory(folder.root, "demo", create = true)
        project.resolve(".git").mkdir()
        project.resolve(".env").writeText("hidden")
        project.resolve("private.pem").writeText("hidden")
        project.resolve("README.md").writeText("not sent to the model")
        val tests = project.resolve("tests").apply { mkdir() }
        tests.resolve("test_smoke.py").writeText("not read")
        tests.resolve(".secret").writeText("hidden")

        val inventory = readProjectInventory(folder.root, "demo")
        assertEquals(listOf("README.md", "tests/", "tests/test_smoke.py"), inventory.paths)
        assertEquals(listOf(ProjectCheck.GitDiff, ProjectCheck.Python), inventory.checks)
    }

    @Test fun acceptsOnlyBoundedStringSteps() {
        assertEquals(listOf("Проверить сборку"), parseProjectPlanSteps("""{"steps":[" Проверить сборку "]}"""))
        assertTrue(parseProjectPlanSteps("""{"steps":[42]}""").isEmpty())
        assertTrue(parseProjectPlanSteps("""{"steps":["password=should-not-be-saved"]}""").isEmpty())
        assertTrue(parseProjectPlanSteps("""{"steps":["x","x","x","x","x","x"]}""").isEmpty())
        assertTrue(parseProjectPlanSteps("""{"steps":["${"x".repeat(241)}"]}""").isEmpty())
    }

    @Test fun savesApprovedPlanWithChecksAndRejectsAnExistingBatch() {
        val plan = LocalProjectPlan("demo", "Verify demo",
            ProjectInventory(listOf("tests/"), listOf(ProjectCheck.GitDiff, ProjectCheck.Python)),
            listOf("Check repository changes", "Run tests"))
        val queue = requireNotNull(ProjectQueue().enqueueApprovedPlan(plan))
        assertEquals(plan.inventory.checks, queue.batchPlan().map { it.check })
        assertEquals(plan.steps, queue.items.first().planSteps)
        assertEquals(queue, ProjectQueue.decode(requireNotNull(queue.encode())))
        assertNull(queue.enqueueApprovedPlan(plan))
        assertNull(ProjectQueue().enqueueApprovedPlan(plan.copy(inventory = ProjectInventory(emptyList(), emptyList()))))
    }
}
