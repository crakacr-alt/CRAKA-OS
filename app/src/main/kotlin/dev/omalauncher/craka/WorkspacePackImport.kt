package dev.omalauncher.craka

import android.content.Context
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import dev.omalauncher.R
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal class WorkspacePackImportError(@StringRes val label: Int, cause: Exception? = null) : IOException(cause)

private const val RELEASE_PATH = "/crakacr-alt/CRAKA-OS/releases/download/"
private val bundledPacks = setOf("v0.2.0-community", "v0.2.1-community", "v0.2.2-community", "v0.3.0-community", "v0.4.0-community", "v0.4.1-community", "v0.5.0-community")
    .associate { RELEASE_PATH + it + "/CRAKA-Starter.crakapack" to WorkspacePack.STARTER } +
    mapOf(
        RELEASE_PATH + "v0.3.0-community/CRAKA-Borealis.crakapack" to WorkspacePack.BOREALIS,
        RELEASE_PATH + "v0.4.0-community/CRAKA-Borealis.crakapack" to WorkspacePack.BOREALIS,
        RELEASE_PATH + "v0.4.1-community/CRAKA-Borealis.crakapack" to WorkspacePack.BOREALIS,
        RELEASE_PATH + "v0.5.0-community/CRAKA-Borealis.crakapack" to WorkspacePack.BOREALIS,
    )

internal fun workspaceUri(raw: String): URI {
    require(raw.length in 1..2048)
    return URI(raw).also {
        require(it.scheme.equals("https", true) && it.host != null && it.rawUserInfo == null && it.rawFragment == null)
    }
}

internal fun loadWorkspacePackLink(
    raw: String,
    bundled: (String) -> WorkspacePack,
    remote: (URI) -> WorkspacePack = ::downloadWorkspacePack,
): WorkspacePack {
    val url = importStage(R.string.craka_pack_link_error) { workspaceUri(raw.trim()) }
    if (url.path.endsWith(".apk", ignoreCase = true)) throw WorkspacePackImportError(R.string.craka_pack_apk_error)
    if (url.host.equals("github.com", ignoreCase = true) && url.port in setOf(-1, 443)) {
        bundledPacks[url.rawPath]?.let { return bundled(it) }
    }
    return remote(url)
}

internal fun readBundledWorkspacePack(context: Context, asset: String = WorkspacePack.STARTER): WorkspacePack =
    importStage(R.string.craka_pack_file_error) {
        context.assets.open(asset).use { parseWorkspacePack(it.readBoundedBytes(WorkspacePack.MAX_BYTES + 1)) }
    }

private fun parseWorkspacePack(bytes: ByteArray): WorkspacePack =
    importStage(R.string.craka_pack_format_error) { WorkspacePack.parse(bytes) }

private fun downloadWorkspacePack(initial: URI): WorkspacePack = importStage(R.string.craka_pack_network_error) {
    var url = initial
    repeat(5) {
        val connection = url.toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            when (connection.responseCode) {
                200 -> return@importStage connection.inputStream.use {
                    parseWorkspacePack(it.readBoundedBytes(WorkspacePack.MAX_BYTES + 1))
                }
                301, 302, 303, 307, 308 -> {
                    val location = connection.getHeaderField("Location") ?: error("No redirect URL")
                    url = workspaceUri(url.resolve(location).toString())
                }
                else -> error("Pack download failed")
            }
        } finally {
            connection.disconnect()
        }
    }
    error("Too many redirects")
}

internal fun readWorkspaceFile(context: Context, uri: Uri, openLink: (String) -> WorkspacePack): WorkspacePack {
    val resolver = context.contentResolver
    val name = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull().orEmpty()
    if (name.endsWith(".apk", ignoreCase = true)) throw WorkspacePackImportError(R.string.craka_pack_apk_error)
    val rawPack = importStage(R.string.craka_pack_file_error) {
        requireNotNull(resolver.openInputStream(uri)).buffered().use { input ->
            input.mark(64)
            val prefix = input.readBoundedBytes(64).decodeToString().removePrefix("\uFEFF").trimStart()
            input.reset()
            if (name.endsWith(".crakapack", ignoreCase = true) || prefix.startsWith('{') || prefix.startsWith('<')) {
                input.readBoundedBytes(WorkspacePack.MAX_BYTES + 1)
            } else {
                null
            }
        }
    }
    return if (rawPack != null) parseWorkspacePack(rawPack) else openLink(readWorkspaceQr(context, uri))
}

internal fun readWorkspaceQr(context: Context, uri: Uri): String = importStage(R.string.craka_pack_qr_error) {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val width = info.size.width
        val height = info.size.height
        val scale = (2400f / maxOf(width, height)).coerceAtMost(1f)
        decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
    }
    try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        if (bitmap.hasAlpha()) {
            for (i in pixels.indices) {
                val color = pixels[i]
                val alpha = Color.alpha(color)
                if (alpha == 255) continue
                fun onWhite(channel: Int) = 255 - ((255 - channel) * alpha + 127) / 255
                pixels[i] = Color.rgb(onWhite(Color.red(color)), onWhite(Color.green(color)), onWhite(Color.blue(color)))
            }
        }
        decodeWorkspaceQr(pixels, bitmap.width, bitmap.height)
    } finally {
        bitmap.recycle()
    }
}

internal fun decodeWorkspaceQr(pixels: IntArray, width: Int, height: Int): String {
    val image = RGBLuminanceSource(width, height, pixels)
    val reader = MultiFormatReader()
    val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.ALSO_INVERTED to true,
    )
    for (fraction in listOf(1f, .7f)) {
        val w = (width * fraction).toInt().coerceAtLeast(1)
        val h = (height * fraction).toInt().coerceAtLeast(1)
        val candidate = if (fraction == 1f) image else image.crop((width - w) / 2, (height - h) / 2, w, h)
        try {
            return reader.decode(BinaryBitmap(HybridBinarizer(candidate)), hints).text
        } catch (_: NotFoundException) {
            reader.reset()
        }
    }
    throw NotFoundException.getNotFoundInstance()
}

private inline fun <T> importStage(@StringRes label: Int, block: () -> T): T = try {
    block()
} catch (e: WorkspacePackImportError) {
    throw e
} catch (e: Exception) {
    throw WorkspacePackImportError(label, e)
}
