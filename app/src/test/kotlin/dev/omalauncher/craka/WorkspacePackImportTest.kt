package dev.omalauncher.craka

import com.google.zxing.BarcodeFormat
import com.google.zxing.NotFoundException
import com.google.zxing.qrcode.QRCodeWriter
import dev.omalauncher.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkspacePackImportTest {
    private val starter = WorkspacePack("engineering", "Starter", AuraMaterial.Liquid, 76, listOf(WorkspaceComponent.Clock), emptyList())
    private val start = "https://github.com/crakacr-alt/CRAKA-OS/releases/download/"

    @Test
    fun publishedStarterLinksUseTheBundledPack() {
        for (version in listOf("0.2.0", "0.2.1", "0.2.2", "0.3.0")) {
            val result = loadWorkspacePackLink(start + "v" + version + "-community/CRAKA-Starter.crakapack?download=1", { starter }) {
                error("Official Starter import should work offline")
            }
            assertSame(starter, result)
        }
    }

    @Test
    fun resolvesBorealisFromItsOwnBundledAsset() {
        val borealis = starter.copy(skin = WorkspaceSkin.Borealis)
        val result = loadWorkspacePackLink(start + "v0.3.0-community/CRAKA-Borealis.crakapack", { asset ->
            assertEquals(WorkspacePack.BOREALIS, asset)
            borealis
        }) { error("Borealis should work offline") }
        assertSame(borealis, result)
    }

    @Test
    fun otherHostsPortsAndPathsUseTheRemotePack() {
        val knownPath = "/crakacr-alt/CRAKA-OS/releases/download/v0.2.2-community/CRAKA-Starter.crakapack"
        for (url in listOf(
            "https://example.test" + knownPath,
            "https://github.com:444" + knownPath,
            "https://github.com" + knownPath.replace("v0.2.2", "v99.0.0"),
        )) {
            val result = loadWorkspacePackLink(url, { error("Unrelated URL was mistaken for Starter") }) {
                assertEquals(url, it.toString())
                starter
            }
            assertSame(starter, result)
        }
    }

    @Test
    fun apkAndNonHttpsLinksGiveDifferentErrors() {
        val apk = assertThrows(WorkspacePackImportError::class.java) {
            loadWorkspacePackLink(start + "v0.2.2-community/CRAKA-OS-Community-0.2.2-arm64.apk", { starter })
        }
        assertEquals(R.string.craka_pack_apk_error, apk.label)
        val invalid = assertThrows(WorkspacePackImportError::class.java) {
            loadWorkspacePackLink("http://example.test/pack.crakapack", { starter })
        }
        assertEquals(R.string.craka_pack_link_error, invalid.label)
    }

    @Test
    fun aRotatedInvertedQrStillDecodes() {
        val url = start + "v0.2.2-community/CRAKA-Starter.crakapack"
        val code = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 240, 240)
        val width = code.width
        val height = code.height
        val pixels = IntArray(width * height) { i -> if (code.get(i / width, width - i % width - 1)) -1 else 0xff000000.toInt() }
        assertEquals(url, decodeWorkspaceQr(pixels, width, height))
    }

    @Test
    fun anImageWithoutACodeIsRejected() {
        assertThrows(NotFoundException::class.java) { decodeWorkspaceQr(IntArray(100 * 100) { -1 }, 100, 100) }
    }
}
