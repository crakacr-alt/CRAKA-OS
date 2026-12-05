package dev.omalauncher.craka

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CharacterPackTest {
    @get:Rule val folder = TemporaryFolder()
    private val image = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
    private val digest = MessageDigest.getInstance("SHA-256").digest(image).joinToString("") { "%02x".format(it) }

    @Test fun validatesAndReadsUsingTheIdleFallback() {
        val pack = CharacterPack(File(folder.root, "active.zip"))
        makePack().inputStream().use { pack.install(it) { actual -> assertArrayEquals(image, actual) } }
        assertArrayEquals(image, pack.clip("listen")?.bytes)
    }

    @Test fun rejectedReplacementPreservesTheCurrentPack() {
        val pack = CharacterPack(File(folder.root, "active.zip"))
        makePack().inputStream().use { pack.install(it) {} }
        makePack(hash = "0".repeat(64)).inputStream().use { input ->
            assertThrows(IllegalArgumentException::class.java) { pack.install(input) {} }
        }
        assertArrayEquals(image, pack.clip("idle")?.bytes)
    }

    @Test fun rejectsTraversalAndExecutableEntries() {
        for (entry in listOf("../escape.png", "behavior.js", "animations/foreign.png")) {
            assertThrows(IllegalArgumentException::class.java) { validateCharacterPack(makePack(extra = entry)) {} }
        }
    }

    private fun makePack(hash: String = digest, extra: String? = null): File {
        val zip = folder.newFile()
        ZipOutputStream(zip.outputStream()).use { out ->
            fun add(path: String, data: ByteArray) {
                out.putNextEntry(ZipEntry(path))
                out.write(data)
                out.closeEntry()
            }
            add("manifest.json", """
                {"schema_version":1,"id":"my-companion","name":"Character","default_state":"idle",
                "fallback":"idle","animations":{"idle":{"file":"animations/idle.png","fps":0,
                "frame_count":1,"loop":true,"sha256":"$hash"}}}
            """.trimIndent().encodeToByteArray())
            add("animations/idle.png", image)
            extra?.let { add(it, image) }
        }
        return zip
    }
}
