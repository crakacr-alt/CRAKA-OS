package dev.omalauncher.craka

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CoreModelTransferTest {
    @Test fun resumeAccountsForExistingBytes() {
        val output = ByteArrayOutputStream()
        val bytes = byteArrayOf(1, 2, 3)
        assertEquals(7L, copyModel(ByteArrayInputStream(bytes), output, Job(), 4, 7) {})
        assertArrayEquals(bytes, output.toByteArray())
    }

    @Test fun oversizedChunkIsNotWritten() {
        val output = ByteArrayOutputStream()
        assertThrows(IllegalStateException::class.java) {
            copyModel(ByteArrayInputStream(byteArrayOf(1, 2, 3)), output, Job(), 4, 6) {}
        }
        assertEquals(0, output.size())
    }

    @Test fun invalidOffsetsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            copyModel(ByteArrayInputStream(byteArrayOf()), ByteArrayOutputStream(), Job(), 8, 7) {}
        }
    }

    @Test fun cancellationDuringReadDoesNotAppendBytes() {
        val job = Job()
        val input = object : InputStream() {
            override fun read(): Int = error("Expected buffered read")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                b[off] = 1
                job.cancel()
                return 1
            }
        }
        val output = ByteArrayOutputStream()
        assertThrows(CancellationException::class.java) {
            copyModel(input, output, job, 0, 7) {}
        }
        assertEquals(0, output.size())
    }
}
