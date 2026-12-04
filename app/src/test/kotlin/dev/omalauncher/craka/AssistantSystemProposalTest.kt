package dev.omalauncher.craka

import org.junit.Assert.*
import org.junit.Test

class AssistantSystemProposalTest {
    @Test fun acceptsOnlyRegisteredActions() {
        assertEquals(SystemProposal.Terminal, parseSystemProposal("{\"action\":\"open_terminal\"}"))
        assertNull(parseSystemProposal("{\"action\":\"unknown\"}"))
        assertNull(parseSystemProposal("{\"action\":\"open_terminal\",\"args\":\"extra data\"}"))
        assertNull(parseSystemProposal("{\"action\":\"open_files\"} trailing"))
        assertEquals(AssistantCommand.Page.Files, SystemProposal.Files.command())
    }

    @Test fun preservesNoteTextAndBoundsFastCommands() {
        assertEquals(AssistantCommand.Note("Read Kotlin Today"), fastAssistantCommand("take a note: Read Kotlin Today"))
        assertEquals(AssistantCommand.Calculate(-11, '+', 22), fastAssistantCommand("calculate -11+22"))
        assertEquals(AssistantCommand.OpenApp("карты", true), fastAssistantCommand("Открой настройки приложения Карты"))
        assertNull(fastAssistantCommand("calculate 1123456789123+2"))
    }
}
