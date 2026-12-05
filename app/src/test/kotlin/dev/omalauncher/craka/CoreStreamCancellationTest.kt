package dev.omalauncher.craka

import java.io.BufferedReader
import java.io.StringReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import org.junit.Assert.assertThrows
import org.junit.Test

class CoreStreamCancellationTest {
    @Test fun cancellationDuringReadStopsBeforeProcessingTheCharacter() {
        val job = Job()
        val reader = object : BufferedReader(StringReader("")) {
            override fun read(): Int {
                job.cancel()
                return -1
            }
        }
        assertThrows(CancellationException::class.java) {
            readModelSse(reader, job) { _, _ -> error("Cancelled stream emitted an event") }
        }
    }
}
