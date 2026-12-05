package dev.omalauncher.voice

import org.junit.Assert.*
import org.junit.Test

class SpeechTransferGateTest {
    @Test fun deleteWaitsForDownloadCompletionAndBlocksRestart() {
        val gate = SpeechTransferGate()
        assertTrue(gate.beginDownload())
        assertFalse(gate.beginDownload())
        assertFalse(gate.requestDelete())
        assertFalse(gate.requestDelete())
        assertFalse(gate.beginDownload())
        assertTrue(gate.finishDownload())
        assertFalse(gate.requestDelete())
        assertFalse(gate.beginDownload())
        gate.finishDelete()
        assertTrue(gate.beginDownload())
        assertFalse(gate.finishDownload())
    }

    @Test fun idleRemovalStartsOnceAndBlocksDownloads() {
        val gate = SpeechTransferGate()
        assertTrue(gate.requestDelete())
        assertFalse(gate.requestDelete())
        assertFalse(gate.beginDownload())
        gate.finishDelete()
        assertTrue(gate.beginDownload())
        assertFalse(gate.finishDownload())
        assertTrue(gate.requestDelete())
    }

    @Test fun normalDownloadCompletionAllowsNextOperation() {
        val gate = SpeechTransferGate()
        assertTrue(gate.beginDownload())
        assertFalse(gate.finishDownload())
        assertTrue(gate.beginDownload())
        assertFalse(gate.finishDownload())
    }
}
