package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalProjectPlanTest {
    @get:Rule val folder = TemporaryFolder()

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
