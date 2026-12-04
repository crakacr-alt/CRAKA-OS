package dev.omalauncher.linux

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExistingGuestTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun detectsInstalledArchWithNoLauncherJournal() {
        val root = folder.newFolder()
        for (path in listOf("usr/bin/bash", "usr/bin/foot", "usr/bin/pacman", "var/lib/pacman/local/ALPM_DB_VERSION", "etc/machine-id")) {
            File(root, path).apply { parentFile!!.mkdirs(); writeText("installed") }
        }
        assertTrue(hasInstalledArch(root))
        assertTrue(hasExistingGuestData(root))
    }

    @Test
    fun leavesAnUnrecognisedGuestWithUserFilesInPlace() {
        val root = folder.newFolder()
        assertFalse(hasExistingGuestData(root))
        val data = File(root, "root/Projects/work.txt")
        data.parentFile!!.mkdirs()
        data.writeText("my project")
        assertFalse(hasInstalledArch(root))
        assertTrue(hasExistingGuestData(root))
        assertTrue(data.isFile)
    }
}
