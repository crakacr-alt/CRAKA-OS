package dev.omalauncher.craka

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CoreCouncilTest {
    @Test fun secondModelOnlyHandlesPlanningAndReview() {
        val primary = ModelSettings(model = "qwen3.5-4b")
        val partner = councilPartnerModel(primary, setOf("qwen3.5-4b", "qwen3.5-0.8b", "qwen3.5-9b"))
        assertEquals("qwen3.5-0.8b", partner)
        assertEquals(partner, councilModelFor(primary, partner, CoreRole.Architect).model)
        assertEquals(partner, councilModelFor(primary, partner, CoreRole.Reviewer).model)
        assertEquals(primary, councilModelFor(primary, partner, CoreRole.Developer))
        assertNull(councilPartnerModel(primary, setOf("qwen3.5-9b", primary.model)))
    }

    @Test fun pcEndpointDoesNotSilentlySwitchToPhone() {
        val primary = ModelSettings("http://192.168.1.5:8080/v1", "pc-model")
        assertNull(councilPartnerModel(primary, setOf("qwen3.5-0.8b")))
        assertEquals(primary, councilModelFor(primary, "qwen3.5-0.8b", CoreRole.Reviewer))
    }

    @Test fun revisionIsReviewedAgainAndCannotClaimPassWithoutVerdict() = runBlocking {
        val roles = mutableListOf<CoreRole>()
        val replies = ArrayDeque(listOf("plan", "draft", "REVISE", "new draft", "unclear"))
        val run = CoreOrchestrator().run(
            "Write a Kotlin function", CoreMode.Council, setOf(CoreRole.Architect, CoreRole.Developer, CoreRole.Reviewer),
            emptyList(), { "fake-model" },
            { role, _, _, _ -> roles += role; replies.removeFirst() }, {},
        )
        assertEquals(listOf(CoreRole.Architect, CoreRole.Developer, CoreRole.Reviewer, CoreRole.Developer, CoreRole.Reviewer), roles)
        assertEquals("new draft", run.result)
        assertEquals(false, run.reviewPassed)
        assertFalse(coreReviewPasses("PASSAGE"))
        assertTrue(coreReviewPasses("PASS: reviewed"))
    }

    @Test fun passingReviewDoesNotTriggerAnotherDraft() = runBlocking {
        val replies = ArrayDeque(listOf("plan", "draft", "PASS"))
        val run = CoreOrchestrator().run(
            "Write a Kotlin function", CoreMode.Council, setOf(CoreRole.Architect, CoreRole.Developer, CoreRole.Reviewer),
            emptyList(), { "fake-model" }, { _, _, _, _ -> replies.removeFirst() }, {},
        )
        assertEquals(true, run.reviewPassed)
        assertEquals("draft", run.result)
        assertTrue(replies.isEmpty())
    }
}
