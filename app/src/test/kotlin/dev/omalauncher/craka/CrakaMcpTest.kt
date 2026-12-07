package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class CrakaMcpTest {
    @Test fun onlyExplicitTrustedHttpsEndpoints() {
        val remote = requireNotNull(parseCrakaMcpRemote("docs", "https://example.org/mcp"))
        assertEquals("mcp_docs", remote.name)
        assertEquals("remote", remote.config().getString("type"))
        assertFalse(remote.config().getBoolean("codemode"))
        assertNull(parseCrakaMcpRemote("bad*", "https://example.org/mcp"))
        assertNull(parseCrakaMcpRemote("docs", "http://example.org/mcp"))
        assertNull(parseCrakaMcpRemote("docs", "https://user:pass@example.org/mcp"))
        assertNull(parseCrakaMcpRemote("docs", "https://example.org/mcp?token=secret"))
    }

    @Test fun knowledgeIsLocalAndRetainsUserTurn() {
        val messages = listOf(Message("user", "widget"))
        assertEquals(messages, systemAwareChat(messages, false))
        val local = systemAwareChat(messages, true)
        assertEquals("system", local.first().role)
        assertTrue(local.first().text.contains("owl-check"))
        assertEquals(messages.single(), local.last())
    }

    @Test fun normalAndMcpSessionsAreDistinct() {
        val remote = requireNotNull(parseCrakaMcpRemote("docs", "https://example.org/mcp"))
        val normal = localOpenCodeCommand(ModelSettings(), "/home/project", "test", null)
        val enabled = localOpenCodeCommand(ModelSettings(), "/home/project", "test", null, listOf(remote))
        assertFalse(normal.contains("https://example.org/mcp"))
        assertTrue(enabled.contains("https://example.org/mcp"))
        assertTrue(enabled.contains("mcp_docs_*"))
        assertTrue(normal.contains("mcp.use"))
    }
}
