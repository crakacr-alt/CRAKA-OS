package dev.omalauncher.linux

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

class BootstrapRecoveryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun onlyAppendsACompleteResponseForTheSavedOffset() {
        assertEquals(100L, rootfsResumeTotal("bytes 30-99/100", 30, 70))
        assertEquals(100L, rootfsResumeTotal("bytes 30-99/100", 30, -1))
        assertEquals(null, rootfsResumeTotal("bytes 0-99/100", 0, 100))
        assertEquals(null, rootfsResumeTotal("bytes 31-99/100", 30, 69))
        assertEquals(null, rootfsResumeTotal("bytes 30-60/100", 30, 31))
        assertEquals(null, rootfsResumeTotal("bytes 30-99/100", 30, 69))
        assertEquals(null, rootfsResumeTotal("bytes 30-99/*", 30, 70))
    }

    @Test
    fun interruptedExtractionLeavesLiveRootAvailableForRetry() {
        val root = File(folder.root, "arch")
        val staging = folder.newFolder("arch-bootstrap-staging")
        File(staging, "root/.local").mkdirs()

        assertTrue(hasExistingGuestData(staging))
        assertFalse(rootfsExtracted(staging))
        assertTrue(canPromoteRootfs(root))
        assertFalse(root.exists())
    }

    @Test
    fun preservesGuestFilesOutsideOfRootHome() {
        val root = folder.newFolder("arch")
        val data = File(root, "home/alarm/work.txt")
        data.parentFile!!.mkdirs()
        data.writeText("my project")

        assertFalse(hasExistingGuestData(root))
        assertFalse(canPromoteRootfs(root))
        assertEquals("my project", data.readText())
    }

    @Test
    fun completedExtractionCheckpointMovesWithTheTree() {
        val root = File(folder.root, "arch")
        val staging = folder.newFolder("arch-bootstrap-staging")
        val checkpoint = ".craka-rootfs-extracted"
        File(staging, checkpoint).createNewFile()

        Files.move(staging.toPath(), root.toPath(), ATOMIC_MOVE)

        assertFalse(staging.exists())
        assertTrue(rootfsExtracted(root))
        assertFalse(canPromoteRootfs(root))
    }
}
