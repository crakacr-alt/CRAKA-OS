package dev.omalauncher.ui.home

import org.junit.Assert.*
import org.junit.Test

class WorkspaceCommandTest {
    @Test fun exactMenuCommandsOnly() {
        assertEquals(WorkspaceCommand.Terminal, parseWorkspaceCommand(" TERMINAL "))
        assertEquals(WorkspaceCommand.Ssh, parseWorkspaceCommand("ssh"))
        assertEquals(WorkspaceCommand.Help, parseWorkspaceCommand("help"))
        assertNull(parseWorkspaceCommand("terminal; echo test"))
        assertNull(parseWorkspaceCommand("ssh host"))
        assertNull(parseWorkspaceCommand("ls -la"))
        assertNull(parseWorkspaceCommand(""))
    }
    @Test fun completionAndHistory() {
        assertEquals(listOf("ssh"), workspaceCompletions("SS"))
        assertEquals(listOf("opencode"), workspaceCompletions("open"))
        assertTrue(workspaceCompletions("ssh host").isEmpty())
        assertEquals(WorkspaceCommand.Status, parseWorkspaceCommand("system"))
        assertEquals(WorkspaceCommand.OpenCode, parseWorkspaceCommand("opencode"))
        assertEquals(listOf("files", "ssh"), workspaceHistory(listOf("ssh", "files"), WorkspaceCommand.Ssh))
    }
}
