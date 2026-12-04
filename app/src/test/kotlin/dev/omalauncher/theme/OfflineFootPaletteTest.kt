package dev.omalauncher.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File

class OfflineFootPaletteTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun regeneratesMissingFootConfigWithoutTheTemplatesDirectory() {
        val parent = folder.newFolder()
        val themeDir = File(parent, "theme").apply { mkdir() }
        val userFile = File(themeDir, "my-terminal-notes.txt").apply { writeText("keep") }
        val missing = File(parent, "not-downloaded")
        val theme = OmarchyTheme("test", emptyList(), mapOf("background" to "#101b27"))
        writeGuestThemeFiles(theme, themeDir, missing)
        assertTrue("background=101b27" in File(themeDir, "foot.ini").readLines())
        File(themeDir, "foot.ini").delete()
        writeGuestThemeFiles(theme, themeDir, missing)
        assertTrue(File(themeDir, "foot.ini").isFile)
        assertEquals("keep", userFile.readText())
    }
    @Test
    fun restoresReadablePaletteWithoutOmarchyTemplates() {
        val lines = offlineFootPalette(emptyMap()).lines()
        assertEquals("[colors-dark]", lines.first())
        assertTrue("background=131e2a" in lines)
        assertTrue("foreground=e2f1f5" in lines)
        assertEquals(8, lines.count { it.startsWith("regular") })
        assertEquals(8, lines.count { it.startsWith("bright") })
    }

    @Test
    fun preservesValidColorsAndRejectsConfigurationSyntax() {
        val result = offlineFootPalette(mapOf("color1" to "#aa8877", "background" to "aabbcc\n[main]"))
        assertTrue("regular1=aa8877" in result.lines())
        assertFalse("[main]" in result)
    }
}
