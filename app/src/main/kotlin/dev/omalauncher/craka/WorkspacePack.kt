package dev.omalauncher.craka

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.theme.Style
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
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest

internal enum class WorkspaceComponent(val key: String, val label: Int, val asset: String, val kind: OwlKind) {
    Workbench("workbench", R.string.craka_pack_workbench, "craka/workspace/workbench.owl", OwlKind.Widget),
    Clock("clock", R.string.craka_pack_clock, "craka/workspace/clock.owl", OwlKind.Widget),
    Battery("battery", R.string.craka_pack_battery, "craka/workspace/battery.owl", OwlKind.Widget),
    Notebook("notebook", R.string.craka_pack_notebook, "craka/workspace/notebook.owl", OwlKind.App),
    QuickPanel("quick-panel", R.string.craka_pack_quick_tools, "craka/workspace/quick-panel.owl", OwlKind.Panel),
    BorealisOverview("borealis-overview", R.string.craka_borealis_overview, "craka/borealis/overview.owl", OwlKind.Widget),
    BorealisProjects("borealis-projects", R.string.craka_borealis_projects, "craka/borealis/projects.owl", OwlKind.Widget),
    BorealisServices("borealis-services", R.string.craka_borealis_services, "craka/borealis/services.owl", OwlKind.Widget),
    BorealisPanel("borealis-panel", R.string.craka_borealis_panel, "craka/borealis/panel.owl", OwlKind.Panel),
}

internal data class WorkspacePack(
    val id: String,
    val title: String,
    val material: AuraMaterial,
    val strength: Int,
    val components: List<WorkspaceComponent>,
    val linux: List<String>,
    val skin: WorkspaceSkin? = null,
) {
    fun filename(component: WorkspaceComponent) = FILE_PREFIX + id + "-" + component.key + ".owl"

    companion object {
        const val FILE_PREFIX = "craka-pack-"
        const val STARTER = "craka/CRAKA-Starter.crakapack"
        const val BOREALIS = "craka/CRAKA-Borealis.crakapack"
        const val MAX_BYTES = 16_384
        private val PACKAGES = setOf("git", "openssh", "neovim", "tmux", "ripgrep", "python", "curl", "bind", "iproute2")
        private val ID = Regex("[a-z][a-z0-9-]{0,31}")

        fun parse(bytes: ByteArray): WorkspacePack {
            require(bytes.size <= MAX_BYTES)
            val json = JSONTokener(bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
            val root = json.nextValue() as JSONObject
            require(json.nextClean() == 0.toChar())
            val keys = root.keys().asSequence().toSet()
            require(keys - "skin" == setOf("version", "id", "title", "aura", "components", "linux"))
            val skin = if (root.has("skin")) WorkspaceSkin.entries.single { it.name.lowercase() == root.get("skin") } else null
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
            return WorkspacePack(id, title, material, strength, components, packages, skin)
        }

        private fun JSONArray.strings(max: Int): List<String> {
            require(length() <= max)
            return List(length()) { get(it) as String }.also { require(it.size == it.toSet().size) }
        }
    }
}

internal data class WorkspaceInstallation(val page: Int?, val quickPanel: String?)

private val workspaceInstallLock = Mutex()

private val olderComponents = mapOf(
    WorkspaceComponent.Workbench to setOf(
        "7fee105a8b94537f9806399038226c4e152d6899c46d1da072960601281a3153",
        "d0d8ebde918281b3e3999853b95c88c3619c3d78de0e261f3506488c99a4054a",
    ),
    WorkspaceComponent.Clock to setOf(
        "eb1e9fab31b9524c9c9c5174364c9348e4d3f59f8c62d3156278cad97b86eb91",
        "57bea6324a6e402dd0e2c47ded1819f6f98cbafafd7c2e95c74f1474522cb190",
    ),
    WorkspaceComponent.Battery to setOf(
        "1e47b5611351abd7fd5fdc6319d7ba14ada62deb53141a8156d49957b79488b6",
        "f6ed17c34a167d374eaff23763ff0251feea0f2b8de36488d0aff26a61380c60",
    ),
    WorkspaceComponent.QuickPanel to setOf("8899b57c84eb6da8731caaf710eb0f89f9652acb722874391a746a5bcbc25c18"),
    WorkspaceComponent.BorealisOverview to setOf(
        "99d46ed16c8fb71cfe7de88eccfb6801ed73c6900e1eff167cff74a6996c40e3",
        "d5f01858eafcde4b2ceffbfa9583ed4ef98f7aee4705a02320443210670ec1e7",
        "94592895ee01ddfc2014761b5e8aaf181235032f6ab68de4105cb58ecbe6970d",
    ),
    WorkspaceComponent.BorealisProjects to setOf("56c2420f5a27321a58def8131e7c15aa9e6ff55f1df477f016add5584b3ba954"),
    WorkspaceComponent.BorealisServices to setOf("3bbfb510b41a33bf329ae4d2f6aed9ba3321b0d0e6496cc26375535e94d77079"),
    WorkspaceComponent.BorealisPanel to setOf("72a2e01afdb9a2f67a7dca46917cf2e9a6bffa5472cfeae0958db1486d280cbb", "f239825f9da3b9a903cb23337c0b3cc4d899071bdab43b401494dbf093e75583"),
)

private fun oldStock(file: File, component: WorkspaceComponent): ByteArray? {
    val expected = olderComponents[component] ?: return null
    if (file.length() !in 1..16_384) return null
    val current = file.inputStream().use { it.readBoundedBytes(16_385) }
    val normalized = current.decodeToString().replace("\r\n", "\n").encodeToByteArray()
    val hash = MessageDigest.getInstance("SHA-256").digest(normalized)
        .joinToString("") { "%02x".format(it) }
    return current.takeIf { hash in expected }
}

internal fun refreshInstalledBorealis(context: Context, dir: File) {
    val stockCards = listOf(WorkspaceComponent.BorealisOverview, WorkspaceComponent.BorealisProjects, WorkspaceComponent.BorealisServices, WorkspaceComponent.BorealisPanel)
    for (component in stockCards) {
        val file = File(dir, WorkspacePack.FILE_PREFIX + "borealis-" + component.key + ".owl")
        if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) || oldStock(file, component) == null) continue
        context.assets.open(component.asset).use { writeAtomically(file, it.readBoundedBytes(64 * 1024)) }
    }
}

internal suspend fun installWorkspacePack(
    context: Context,
    runtime: Runtime,
    pack: WorkspacePack,
    usePanel: Boolean,
    makeDefault: Boolean,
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
        when (pack.skin) {
            WorkspaceSkin.Borealis -> runtime.themes.useBorealis()
            WorkspaceSkin.Classic -> runtime.themes.leaveBorealis()
            null -> Unit
        }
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
        val appearance = runtime.aura.appearance.copy(material = pack.material, strength = pack.strength)
        runtime.aura.update(pack.skin?.let {
            appearance.copy(
                skin = it, useThemeBackdrop = false, useCustomBackdrop = false,
                borealisPanel = if (it == WorkspaceSkin.Borealis) panel else appearance.borealisPanel,
            )
        } ?: appearance)
        if (makeDefault && page != null && page in 1..99) runtime.style.update { it.with(Style.HOME_PAGE, page) }
        if (usePanel && panel != null) runtime.gestures.swipeDown = panel
        runtime.finishWelcome()
    }
    WorkspaceInstallation(page, panel)
}
