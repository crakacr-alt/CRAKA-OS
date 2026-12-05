package dev.omalauncher.craka

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoreModelDownloadTest {
    @get:Rule val directory = TemporaryFolder()
    private val model = CoreModel("test", "Test", "Q4", 8, "")

    @Test
    fun installedModelsAndResumableBytesReduceStorageEstimate() {
        val part = File(directory.root, "${model.fileName}.part")
        assertEquals(8L, model.remainingDownloadBytes(directory.root))
        part.writeText("GGUF")
        assertEquals(4L, model.remainingDownloadBytes(directory.root))
        part.writeText("GGUF00000")
        assertEquals(8L, model.remainingDownloadBytes(directory.root))
        val installed = File(directory.root, model.fileName)
        installed.writeText("junk0000")
        assertEquals(8L, model.remainingDownloadBytes(directory.root))
        installed.writeText("GGUF0000")
        assertEquals(0L, model.remainingDownloadBytes(directory.root))
    }
}
