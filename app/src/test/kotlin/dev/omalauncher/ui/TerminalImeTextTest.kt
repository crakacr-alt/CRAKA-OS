package dev.omalauncher.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TerminalImeTextTest {
    @Test
    fun enterAloneDeliversPendingWordFirst() {
        assertEquals(listOf("ls", "ENTER"), trace("ls", "\n"))
        assertEquals(listOf("привет", "ENTER"), trace("привет", "\r\n"))
    }

    @Test
    fun commitIncludesItsOwnReplacement() {
        assertEquals(listOf("echo", "ENTER"), trace("ech", "echo\n"))
        assertEquals(listOf("one", "ENTER", "two", "ENTER"), trace("", "one\r\ntwo\r"))
        assertEquals(listOf("ENTER"), trace("", "\n"))
    }

    private fun trace(pending: String, committed: String) = buildList {
        deliverTerminalImeText(pending, committed, { add(it.toString()) }, { add("ENTER") })
    }
}
