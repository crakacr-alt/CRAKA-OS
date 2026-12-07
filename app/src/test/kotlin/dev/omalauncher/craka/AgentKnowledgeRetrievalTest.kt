package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class AgentKnowledgeRetrievalTest {
    @Test fun russianWidgetQueryRetrievesRelevantInstalledDocs() {
        val documents = linkedMapOf(
            "widgets/docs/home.md" to "OWL widget layout and widget configuration live in installed examples.",
            "linux.md" to "Arch Linux packages and shell processes run under proot without systemd."
        )
        val found = retrieveCrakaKnowledge("создай виджет", documents, 200)
        assertTrue(found.contains("widgets/docs/home.md"))
        assertFalse(found.contains("linux.md"))
        assertTrue(found.length <= 200)
    }

    @Test fun neverAttachesReferencesToExternalChat() {
        val messages = listOf(Message("user", "question"))
        assertEquals(messages, systemAwareChat(messages, false, "local-only excerpt"))
        assertTrue(systemAwareChat(messages, true, "local-only excerpt").first().text.contains("local-only excerpt"))
        assertEquals("", retrieveCrakaKnowledge("xyzxyz", mapOf("a.md" to "A long unrelated document with no relevant terms.")))
    }
}
