package dev.omalauncher.craka

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.upgrade.writeAtomically
import dev.omalauncher.widgets.Screen
import dev.omalauncher.widgets.lang.Compiler
import dev.omalauncher.widgets.lang.OwlKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal enum class WorkspaceComponent(val key: String, val label: Int, val asset: String, val kind: OwlKind) {
    Workbench("workbench", R.string.craka_pack_workbench, "craka/workspace/workbench.owl", OwlKind.Widget),
    Clock("clock", R.string.craka_pack_clock, "craka/workspace/clock.owl", OwlKind.Widget),
    Battery("battery", R.string.craka_pack_battery, "craka/workspace/battery.owl", OwlKind.Widget),
    Notebook("notebook", R.string.craka_pack_notebook, "craka/workspace/notebook.owl", OwlKind.App),
    QuickPanel("quick-panel", R.string.craka_pack_quick_tools, "craka/workspace/quick-panel.owl", OwlKind.Panel),
}

internal data class WorkspacePack(
    val id: String,
    val title: String,
    val material: AuraMaterial,
    val strength: Int,
    val components: List<WorkspaceComponent>,
    val linux: List<String>,
) {
    fun filename(component: WorkspaceComponent) = FILE_PREFIX + id + "-" + component.key + ".owl"

    companion object {
        const val FILE_PREFIX = "craka-pack-"
        const val STARTER = "craka/CRAKA-Starter.crakapack"
        const val MAX_BYTES = 16_384
        private val PACKAGES = setOf("git", "openssh", "neovim", "tmux", "ripgrep", "python", "curl", "bind", "iproute2")
        private val ID = Regex("[a-z][a-z0-9-]{0,31}")

        fun parse(bytes: ByteArray): WorkspacePack {
            require(bytes.size <= MAX_BYTES)
            val json = JSONTokener(bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
            val root = json.nextValue() as JSONObject
            require(json.nextClean() == 0.toChar())
            require(root.keys().asSequence().toSet() == setOf("version", "id", "title", "aura", "components", "linux"))
            require(root.get("version") == 1)
            val id = root.get("id") as String
            val title = root.get("title") as String
            require(ID.matches(id) && title.length in 1..70 && title.isNotBlank())
            require(title.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() })
            val aura = root.getJSONObject("aura")
            require(aura.keys().asSequence().toSet() == setOf("material", "strength"))
            val material = AuraMaterial.entries.single { it.name.lowercase() == aura.get("material") }
            val strength = aura.get("strength") as Int
            require(strength in 0..100)
            val components = root.getJSONArray("components").strings(WorkspaceComponent.entries.size)
                .map { key -> WorkspaceComponent.entries.single { it.key == key } }
            require(components.isNotEmpty())
            val packages = root.getJSONArray("linux").strings(PACKAGES.size)
            require(PACKAGES.containsAll(packages))
            return WorkspacePack(id, title, material, strength, components, packages)
        }

        private fun JSONArray.strings(max: Int): List<String> {
            require(length() <= max)
            return List(length()) { get(it) as String }.also { require(it.size == it.toSet().size) }
        }
    }
}

internal fun workspaceUri(raw: String): URI {
    require(raw.length in 1..2048)
    return URI(raw).also {
        require(it.scheme.equals("https", true) && it.host != null && it.rawUserInfo == null && it.rawFragment == null)
    }
}

internal fun downloadWorkspacePack(raw: String): WorkspacePack {
    var url = workspaceUri(raw)
    repeat(5) {
        val connection = url.toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            when (connection.responseCode) {
                200 -> return connection.inputStream.use { WorkspacePack.parse(it.readBoundedBytes(WorkspacePack.MAX_BYTES + 1)) }
                301, 302, 303, 307, 308 -> url = workspaceUri(url.resolve(connection.getHeaderField("Location") ?: error("No redirect URL")).toString())
                else -> error("Pack download failed")
            }
        } finally {
            connection.disconnect()
        }
    }
    error("Too many redirects")
}

internal fun workspaceQrLink(context: Context, uri: Uri): String {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val width = info.size.width
        val height = info.size.height
        val scale = (1600f / maxOf(width, height)).coerceAtMost(1f)
        decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
    }
    try {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(bitmap.width, bitmap.height, pixels)))
        val result = MultiFormatReader().decode(image, mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
            DecodeHintType.TRY_HARDER to true,
        ))
        return workspaceUri(result.text.trim()).toString()
    } finally {
        bitmap.recycle()
    }
}

internal data class WorkspaceInstallation(val page: Int?, val quickPanel: String?)

private val workspaceInstallLock = Mutex()

private val olderComponents = mapOf(
    WorkspaceComponent.Workbench to "7fee105a8b94537f9806399038226c4e152d6899c46d1da072960601281a3153",
    WorkspaceComponent.Clock to "eb1e9fab31b9524c9c9c5174364c9348e4d3f59f8c62d3156278cad97b86eb91",
    WorkspaceComponent.Battery to "1e47b5611351abd7fd5fdc6319d7ba14ada62deb53141a8156d49957b79488b6",
)

private fun oldStock(file: File, component: WorkspaceComponent): ByteArray? {
    val expected = olderComponents[component] ?: return null
    if (file.length() !in 1..16_384) return null
    val current = file.inputStream().use { it.readBoundedBytes(16_385) }
    val normalized = current.decodeToString().replace("\r\n", "\n").encodeToByteArray()
    val hash = MessageDigest.getInstance("SHA-256").digest(normalized)
        .joinToString("") { "%02x".format(it) }
    return current.takeIf { hash == expected }
}

internal suspend fun installWorkspacePack(
    context: Context,
    runtime: Runtime,
    pack: WorkspacePack,
    usePanel: Boolean,
): WorkspaceInstallation = workspaceInstallLock.withLock {
    val engine = runtime.widgets
    withTimeout(20_000) { snapshotFlow { engine.loaded }.first { it } }
    val componentData = withContext(Dispatchers.IO) {
        pack.components.associateWith { component ->
            context.assets.open(component.asset).use { it.readBoundedBytes(256 * 1024) }.also {
                check(Compiler.compile(it.decodeToString()).kind == component.kind)
            }
        }
    }
    val tiles = pack.components.filter { it.kind == OwlKind.Widget }
    val panel = pack.components.firstOrNull { it.kind == OwlKind.Panel }?.let(pack::filename)
    val existingPage = tiles.firstNotNullOfOrNull { engine.layout.page(pack.filename(it), Screen.MAIN) }
    val page = if (tiles.isEmpty()) null else existingPage ?: ((engine.itemsByPageOn(Screen.MAIN).keys.maxOrNull() ?: 0).coerceAtLeast(0) + 1)
    // Commit the bounded write and its placements together even if the screen is closed mid-install.
    withContext(NonCancellable) {
        withContext(Dispatchers.IO) {
            val created = mutableListOf<File>()
            val originals = mutableMapOf<File, ByteArray>()
            try {
                for ((component, bytes) in componentData) {
                    val file = File(engine.dir, pack.filename(component))
                    if (Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                        check(Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
                        oldStock(file, component)?.let { original ->
                            writeAtomically(file, bytes)
                            originals[file] = original
                        }
                    } else {
                        writeAtomically(file, bytes)
                        created.add(file)
                    }
                }
            } catch (e: Exception) {
                created.forEach { it.delete() }
                originals.forEach { (file, original) -> writeAtomically(file, original) }
                throw e
            }
        }
        if (page != null) {
            for (tile in tiles) {
                val name = pack.filename(tile)
                if (engine.layout.page(name, Screen.MAIN) == null) engine.layout.setPage(name, page, Screen.MAIN)
            }
        }
        runtime.aura.update(runtime.aura.appearance.copy(material = pack.material, strength = pack.strength))
        if (usePanel && panel != null) runtime.gestures.swipeDown = panel
        runtime.finishWelcome()
    }
    WorkspaceInstallation(page, panel)
}
