package dev.omalauncher.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechDownloadRecoveryTest {
    @Test fun acceptsOnlyTheRequestedRange() {
        assertTrue(speechContentRangeMatches("bytes 4-9/10", 4, 10))
        assertTrue(speechContentRangeMatches("bytes 0-9/10", 0, 10))
        assertFalse(speechContentRangeMatches("bytes 3-9/10", 4, 10))
        assertFalse(speechContentRangeMatches("bytes 4-8/10", 4, 10))
        assertFalse(speechContentRangeMatches("bytes 4-9/11", 4, 10))
        assertFalse(speechContentRangeMatches(null, 4, 10))
        assertFalse(speechContentRangeMatches("bytes 10-9/10", 10, 10))
    }

    @Test fun rejectsChunksThatWouldExceedExpectedSize() {
        assertTrue(speechChunkFits(4, 6, 10))
        assertTrue(speechChunkFits(10, 0, 10))
        assertFalse(speechChunkFits(4, 7, 10))
        assertFalse(speechChunkFits(11, 0, 10))
        assertFalse(speechChunkFits(-1, 1, 10))
        assertFalse(speechChunkFits(4, -1, 10))
        assertFalse(speechChunkFits(Long.MAX_VALUE, 1, Long.MAX_VALUE))
    }
}
