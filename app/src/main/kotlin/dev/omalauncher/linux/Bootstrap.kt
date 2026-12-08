package dev.omalauncher.linux

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.annotation.StringRes
import dev.omalauncher.R
import dev.omalauncher.craka.CORE_ENGINE_DIR
import dev.omalauncher.craka.CORE_MODEL_HOME
import dev.omalauncher.system.CountingInputStream
import dev.omalauncher.storage.LauncherData
import dev.omalauncher.widgets.lang.hex
import dev.omalauncher.net.openHttp
import dev.omalauncher.upgrade.Provisioner
import dev.omalauncher.upgrade.StepJournal
import dev.omalauncher.upgrade.writeAtomically
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread

private const val TAG = "bootstrap"
private const val ROOTFS_URL = "http://os.archlinuxarm.org/os/ArchLinuxARM-aarch64-latest.tar.gz"
private const val TARBALL = "ArchLinuxARM-aarch64-latest.tar.gz"
private const val ROOTFS_STEP = "rootfs"
private const val ROOTFS_EXTRACTED = ".craka-rootfs-extracted"

private const val NETWORK_TRIES = 3

private const val FORK_CHECK_SECONDS = 30L

private const val TARBALL_SPACE = 900_000_000L

private const val SYSTEM_SPACE = 2_100_000_000L

private class NoRetry(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

private fun Throwable.outOfSpace() =
    generateSequence(this) { it.cause }.any {
        (it is ErrnoException && it.errno == OsConstants.ENOSPC) || it.message?.contains("ENOSPC") == true
    }

private fun gigabytes(bytes: Long) = "%.1f GB".format(bytes / 1e9)

private val PACKAGES =
    listOf(
        "foot", "ttf-dejavu", "btop", "fastfetch", "ttf-jetbrains-mono", "ttf-nerd-fonts-symbols-mono",
        "neovim", "starship", "eza", "bat", "fd", "ripgrep", "fzf", "zoxide", "tmux", "gum", "jq", "tealdeer",
        "man-db", "less", "dua-cli", "inxi", "whois", "git", "bash-completion", "pulseaudio", "pulseaudio-alsa", "micro",
        // What scripts and the Arch wiki take for granted: `hostname`, and `sudo -u` to run a service as its own user
        // (`su postgres` says the account expired, as Arch locks system accounts).
        "inetutils", "sudo",
    )

/** Omarchy's Winamp-style player; not in Arch's ARM repos, but upstream ships an arm64 build. */
private const val CLIAMP_VERSION = "v2.3.0"
private const val CLIAMP_URL = "https://github.com/bjarneo/cliamp/releases/download/$CLIAMP_VERSION/cliamp-linux-arm64"
private const val CLIAMP_SHA256 = "827b4aa879feecab33ea621dc1460c60ffa765c210b5046d679ce5a4073d2b32"

/** Firmware and kernel modules are useless under proot; pacman never unpacks them. */
private const val NO_EXTRACT = "NoExtract = usr/lib/firmware/* usr/lib/modules/*"

val CORE_PACKAGES = PACKAGES.toSet()

enum class Stage(
    @StringRes val label: Int,
) {
    Download(R.string.linux_stage_download),
    Extract(R.string.linux_stage_extract),
    Configure(R.string.linux_stage_configure),
    Packages(R.string.linux_stage_packages),
    Agents(R.string.linux_stage_agents),
}

sealed interface LinuxState {
    data object Checking : LinuxState

    data object NotInstalled : LinuxState

    data class Installing(
        val stage: Stage,
        val step: String,
        val progress: Float?,
        val log: List<String>,
    ) : LinuxState

    data class Failed(
        val stage: Stage,
        val message: String,
        val log: List<String>,
    ) : LinuxState

    data object Installed : LinuxState

    data object Removing : LinuxState
}

private class Step(
    val id: String,
    val stage: Stage,
    @StringRes val label: Int,
    val network: Boolean,
    val optional: Boolean = false,
    val isDone: (() -> Boolean)? = null,
    val run: suspend () -> Unit,
)

class Bootstrap(
    private val context: Context,
    private val proot: Proot,
    private val agents: AgentStore,
    private val pacman: Pacman,
    private val provisioner: Provisioner,
) {
    private val _state = MutableStateFlow<LinuxState>(LinuxState.Checking)
    val state = _state.asStateFlow()

    val isInstalled get() = _state.value == LinuxState.Installed

    val wanted get() = journal.setupComplete || choiceFile.exists() || hasInstalledArch(proot.rootfs)

    private val _updates = MutableStateFlow<JobState>(JobState.Idle)
    val updates = _updates.asStateFlow()

    private val log = OutputTail(200)
    private val journal = StepJournal(File(proot.filesDir, "rootfs-steps.json"))
    private val rootfsStaging = File(proot.filesDir, "arch-bootstrap-staging")

    private val choiceFile get() = File(proot.filesDir, "setup-agents")
    private val crakaModelDir get() = File(proot.home, CORE_MODEL_HOME)

    val chosenAgents: List<Agent>
        get() = runCatching { choiceFile.readLines() }.getOrDefault(emptyList()).mapNotNull { bin -> AGENTS.find { it.bin == bin } }

    fun choose(picked: List<Agent>) {
        proot.filesDir.mkdirs()
        choiceFile.writeText(picked.joinToString("") { it.bin + "\n" })
    }

    private var stage = Stage.Download
    private var step = ""

    private val steps =
        listOf(
            Step(ROOTFS_STEP, Stage.Download, R.string.linux_step_download, network = true) { installRootfs() },
            Step("etc-2", Stage.Configure, R.string.linux_step_configure, network = false) { configure() },
            Step("forks-1", Stage.Configure, R.string.linux_step_forks, network = false, isDone = { journal.setupComplete }) {
                checkForks()
            },
            Step("machine-id-1", Stage.Configure, R.string.linux_step_configure, network = false) { writeMachineId() },
            Step("keyring-1", Stage.Configure, R.string.linux_step_keyring, network = false) {
                guest("pacman-key --init && pacman-key --populate archlinuxarm")
            },
            // The ALARM image ships a kernel and firmware (~1 GB, split into sub-packages) we can't use.
            Step("no-kernel-1", Stage.Configure, R.string.linux_step_no_kernel, network = false) {
                guest("pacman -Rdd --noconfirm linux-aarch64 \$(pacman -Qq | grep ^linux-firmware); true")
            },
            Step("packages-2", Stage.Packages, R.string.linux_step_packages, network = true) {
                ensurePacmanStarts()
                try {
                    guest(pacmanInstall(PACKAGES, refresh = true))
                } catch (e: IllegalStateException) {
                    if (Mirrors.downloadFailed(log.toList())) Mirrors.rotate(proot.rootfs, log.toList())
                    throw e
                }
            },
            Step("craka-dev-packages-1", Stage.Packages, R.string.craka_dev_tools, network = true, optional = true) {
                guest(pacmanInstall(listOf("openssh", "curl", "bind", "iproute2", "python", "make"), refresh = false))
            },
            Step("keymap-1", Stage.Packages, R.string.linux_step_keymap, network = false, isDone = { proot.keymap.exists() }) { compileKeymap() },
            Step("cliamp-$CLIAMP_VERSION", Stage.Packages, R.string.linux_step_cliamp, network = true) { installCliamp() },
            Step("craka-model-2", Stage.Agents, R.string.craka_ai_install, network = true, optional = true,
                isDone = {
                    val models = crakaModelDir
                    File(models, "$CORE_ENGINE_DIR/llama-server").canExecute() &&
                        (File(models, "model-1.ready").isFile || File(models, "qwen3.5-0.8b.gguf").length() == 563036064L)
                },
            ) {
                guest(crakaInstallerCommand())
            },
        )

    private fun crakaInstallerCommand(engineOnly: Boolean = false): String {
        val path = File(crakaModelDir, "install-local-model.sh")
        context.assets.open("craka/install-local-model.sh").use { input ->
            writeAtomically(path, input.readBytes())
        }
        return "bash /root/$CORE_MODEL_HOME/${path.name}" + if (engineOnly) " --engine-only" else ""
    }

    internal suspend fun ensureCrakaEngine() = withContext(Dispatchers.IO) {
        pacman.lock.withLock {
            check(isInstalled && !proot.stopped) { text(R.string.craka_ai_install) }
            val (ok, tail) = proot.runJob(crakaInstallerCommand(engineOnly = true))
            check(ok) { tail.toList().lastOrNull() ?: text(R.string.craka_ai_install) }
        }
    }

    private fun Step.done() = isDone?.invoke() ?: (id in journal)

    private suspend fun Step.attempt() {
        repeat(if (network) NETWORK_TRIES - 1 else 0) { n ->
            try {
                return run()
            } catch (e: Exception) {
                if (e is NoRetry || e is CancellationException) throw e
                log.add(text(R.string.linux_log_retrying, "${e.message}", n + 2, NETWORK_TRIES))
                kotlinx.coroutines.delay(5_000L * (n + 1))
            }
        }
        run()
    }

    suspend fun run() =
        withContext(Dispatchers.IO) {
            try {
                recoverExistingGuest()
                when {
                    journal.setupComplete -> update()
                    !choiceFile.exists() -> {
                        _state.value = LinuxState.NotInstalled
                        return@withContext
                    }
                    else -> setup()
                }
                _state.value = LinuxState.Installed
            } catch (e: Throwable) {
                if (cancelled) {
                    Log.i(TAG, "setup cancelled")
                    return@withContext
                }
                Log.e(TAG, "setup failed", e)
                _state.value = LinuxState.Failed(stage, e.message ?: e.toString(), log.toList())
            }
        }

    private fun recoverExistingGuest() {
        if (journal.setupComplete || ROOTFS_STEP in journal || rootfsExtracted(proot.rootfs) || !hasInstalledArch(proot.rootfs)) return
        for (step in listOf(ROOTFS_STEP, "etc-2", "forks-1", "machine-id-1", "keyring-1", "no-kernel-1", "packages-2")) {
            journal.mark(step)
        }
        journal.completeSetup()
    }

    suspend fun installedWhileStopped(): Boolean = withContext(Dispatchers.IO) {
        recoverExistingGuest()
        if (!journal.setupComplete) return@withContext false
        _state.value = LinuxState.Installed
        true
    }

    @Volatile private var cancelled = false

    @Volatile private var connection: HttpURLConnection? = null

    val cancellable get() = !journal.setupComplete && !cancelled

    /**
     * Stops an install that hasn't completed: the download and the unpack stop at their next block. The caller kills
     * guest commands, waits for [run] to return, then calls [remove]. False when there's nothing to cancel.
     */
    fun cancel(): Boolean {
        if (!cancellable) return false
        cancelled = true
        connection?.disconnect()
        return true
    }

    private fun checkCancelled() {
        if (cancelled) throw CancellationException("cancelled")
    }

    suspend fun install(picked: List<Agent>) {
        choose(picked)
        run()
    }

    /**
     * Deletes the rootfs and what we recorded about it. Callers stop guest
     * processes first. Launcher data (themes, widgets) lives outside it and stays.
     */
    suspend fun remove() =
        withContext(Dispatchers.IO) {
            _state.value = LinuxState.Removing
            backlog = emptyList()
            pacman.lock.withLock {
                try {
                    LauncherData.deleteTree(proot.rootfs)
                } catch (e: Exception) {
                    Log.e(TAG, "rootfs not fully deleted", e)
                }
                try {
                    LauncherData.deleteTree(rootfsStaging)
                } catch (e: Exception) {
                    Log.e(TAG, "rootfs staging not fully deleted", e)
                }
                journal.reset()
                provisioner.forgetAll()
                choiceFile.delete()
                proot.keymap.delete()
                context.cacheDir.listFiles { f -> f.name.startsWith(TARBALL) }?.forEach { it.delete() }
                log.clear()
                cancelled = false
            }
            _state.value = LinuxState.NotInstalled
        }

    private suspend fun setup() {
        for (step in steps) {
            if (step.done()) continue
            checkCancelled()
            report(step.stage, text(step.label))
            try {
                step.attempt()
                journal.mark(step.id)
            } catch (e: Exception) {
                if (!step.optional || e is CancellationException) throw e
                log.add(text(R.string.linux_log_step_failed, text(step.label), "${e.message}"))
            }
        }
        installAgents()
        checkCancelled()
        journal.completeSetup()
        File(proot.rootfs, ROOTFS_EXTRACTED).delete()
        File(context.cacheDir, TARBALL).delete()
    }

    private suspend fun update() {
        val pending = steps.filterNot { it.done() }
        val blocking = pending.takeWhile { !it.network }
        for (step in blocking) {
            report(step.stage, text(step.label))
            step.run()
            journal.mark(step.id)
        }
        backlog = pending.drop(blocking.size)
    }

    private var backlog: List<Step> = emptyList()

    private val backlogRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    suspend fun runBacklog() {
        if (!backlogRunning.compareAndSet(false, true)) return
        try {
            runSteps()
        } finally {
            backlogRunning.set(false)
        }
    }

    private suspend fun runSteps() =
        withContext(Dispatchers.IO) {
            var attempted = false
            for (step in backlog) {
                try {
                    pacman.lock.withLock {
                        if (!journal.setupComplete || _state.value == LinuxState.Removing) return@withContext
                        if (step.done()) return@withLock
                        attempted = true
                        _updates.value = JobState.Working(step.label, emptyList())
                        step.attempt()
                        journal.mark(step.id)
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "update step ${step.id} failed", e)
                    _updates.value = JobState.Failed(log.toList().takeLast(12) + (e.message ?: e.toString()))
                    return@withContext
                }
            }
            if (attempted) _updates.value = JobState.Idle
        }

    private suspend fun installAgents() {
        val chosen = chosenAgents
        for (agent in chosen) {
            if (agents.isInstalled(agent)) continue
            checkCancelled()
            try {
                report(Stage.Agents, text(R.string.linux_step_agent, agent.name))
                guest(agents.installScript(agent))
                agents.onInstalled(agent)
            } catch (e: IllegalStateException) {
                log.add(text(R.string.linux_log_agent_failed, agent.name))
            }
        }
        chosen.firstOrNull { agents.isInstalled(it) }?.let(agents::choose)
    }

    private fun report(
        stage: Stage,
        step: String,
        progress: Float? = null,
    ) {
        this.stage = stage
        this.step = step
        if (journal.setupComplete && _state.value == LinuxState.Installed) return
        _state.value = LinuxState.Installing(stage, step, progress, log.toList())
    }

    private fun installRootfs() {
        check(!journal.setupComplete) { "refusing to replace a set-up system" }
        if (rootfsExtracted(proot.rootfs)) return
        if (!canPromoteRootfs(proot.rootfs)) throw NoRetry(text(R.string.craka_arch_preserved))
        if (rootfsExtracted(rootfsStaging)) {
            promoteRootfs()
            return
        }
        LauncherData.deleteTree(rootfsStaging)
        val tarball =
            try {
                obtainTarball()
            } catch (e: Exception) {
                throw if (e.outOfSpace()) outOfSpace(e) else e
            }
        try {
            requireSpace(SYSTEM_SPACE)
            Files.createDirectory(rootfsStaging.toPath())
            extract(tarball, rootfsStaging)
            check(File(rootfsStaging, "usr/bin/bash").isFile && File(rootfsStaging, "usr/bin/pacman").isFile) {
                text(R.string.linux_error_cut_short)
            }
            journal.reset()
            provisioner.forgetAll()
            check(File(rootfsStaging, ROOTFS_EXTRACTED).createNewFile())
        } catch (e: Exception) {
            runCatching { LauncherData.deleteTree(rootfsStaging) }
                .onFailure { Log.w(TAG, "rootfs staging not fully deleted", it) }
            if (e is NoRetry || e is CancellationException || e.outOfSpace()) {
                throw if (e is NoRetry || e is CancellationException) e else outOfSpace(e)
            }
            if (tarball.parentFile == context.cacheDir) tarball.delete()
            throw e
        }
        promoteRootfs()
        tarball.delete()
    }

    private fun promoteRootfs() {
        checkCancelled()
        if (!canPromoteRootfs(proot.rootfs)) throw NoRetry(text(R.string.craka_arch_preserved))
        Files.move(rootfsStaging.toPath(), proot.rootfs.toPath(), ATOMIC_MOVE)
    }

    private fun requireSpace(bytes: Long) {
        val free = proot.filesDir.usableSpace
        if (free < bytes) {
            throw NoRetry(text(R.string.linux_error_no_space, gigabytes(bytes), gigabytes(free)))
        }
    }

    private fun outOfSpace(e: Exception) =
        NoRetry(text(R.string.linux_error_out_of_space, gigabytes(TARBALL_SPACE + SYSTEM_SPACE)), e)

    /** The server's "latest" moves: a download resumes only while If-Range says it's still the same file. */
    private fun obtainTarball(): File {
        val external = context.getExternalFilesDir(null)?.let { File(it, TARBALL) }
        if (external != null && external.exists()) return external
        val target = File(context.cacheDir, TARBALL)
        if (target.exists()) return target
        val partial = File(context.cacheDir, "$TARBALL.part")
        val validator = File(context.cacheDir, "$TARBALL.version")
        requireSpace(TARBALL_SPACE - (if (partial.exists()) partial.length() else 0L) + SYSTEM_SPACE)
        report(Stage.Download, text(R.string.linux_step_download), 0f)
        val conn = openHttp(ROOTFS_URL)
        connection = conn
        try {
            checkCancelled()
            download(conn, partial, validator)
        } finally {
            connection = null
            conn.disconnect()
        }
        checkCancelled()
        check(partial.renameTo(target)) { text(R.string.linux_error_move_download) }
        validator.delete()
        return target
    }

    private fun download(
        conn: HttpURLConnection,
        partial: File,
        validator: File,
    ) {
        val savedVersion = validator.takeIf { partial.isFile && it.isFile }?.readText()
            ?.takeIf { it.isNotBlank() && !it.startsWith("W/", ignoreCase = true) }
        val have = if (savedVersion != null) partial.length() else 0L
        conn.setRequestProperty("Accept-Encoding", "identity")
        if (have > 0) {
            conn.setRequestProperty("Range", "bytes=$have-")
            conn.setRequestProperty("If-Range", savedVersion)
        }
        val code = conn.responseCode
        val resumed = code == HttpURLConnection.HTTP_PARTIAL
        val version = conn.getHeaderField("ETag")?.takeUnless { it.startsWith("W/", ignoreCase = true) }
            ?: conn.getHeaderField("Last-Modified")
        val total = when (code) {
            HttpURLConnection.HTTP_OK -> conn.contentLengthLong
            HttpURLConnection.HTTP_PARTIAL -> rootfsResumeTotal(conn.getHeaderField("Content-Range"), have, conn.contentLengthLong)
                ?.takeIf { version == null || version == savedVersion }
            else -> null
        }
        if (total == null) {
            if (resumed || (code == 416 && have > 0)) {
                Files.deleteIfExists(validator.toPath())
                Files.deleteIfExists(partial.toPath())
            }
            if (resumed) error(text(R.string.linux_error_cut_short))
            error(text(R.string.linux_error_http, code))
        }
        val start = if (resumed) have else 0L
        if (!resumed) partial.outputStream().use {}
        if (version != null) validator.writeText(version)
        else if (!resumed) Files.deleteIfExists(validator.toPath())
        conn.inputStream.use { input ->
            java.io.FileOutputStream(partial, resumed).use { out ->
                val buf = ByteArray(1 shl 16)
                var done = start
                var lastReport = 0L
                while (true) {
                    checkCancelled()
                    val n = input.read(buf)
                    if (n < 0) break
                    check(total < 0 || n <= total - done) { text(R.string.linux_error_cut_short) }
                    out.write(buf, 0, n)
                    done += n
                    if (done - lastReport > 4 shl 20) {
                        lastReport = done
                        report(
                            Stage.Download,
                            if (total > 0) text(R.string.linux_step_downloaded, done shr 20, total shr 20) else text(R.string.linux_step_downloaded_unknown, done shr 20),
                            if (total > 0) done.toFloat() / total else null,
                        )
                    }
                }
            }
        }
        check(total <= 0 || partial.length() == total) { text(R.string.linux_error_cut_short) }
    }

    private fun extract(tarball: File, root: File) {
        report(Stage.Extract, text(R.string.linux_step_extract_start), 0f)
        val total = tarball.length()
        val counter = CountingInputStream(tarball.inputStream())
        val gzip = GZIPInputStream(BufferedInputStream(counter, 1 shl 16), 1 shl 16)
        TarArchiveInputStream(gzip).use { tar ->
            var count = 0
            val pendingLinks = linkedMapOf<File, File>()
            while (true) {
                checkCancelled()
                val entry = tar.nextEntry ?: break
                val name = entry.name.removePrefix("./").trimEnd('/')
                if (name.isEmpty() || skipEntry(name)) continue
                val file = File(root, name)
                file.parentFile?.mkdirs()
                when {
                    entry.isDirectory -> file.mkdirs()
                    entry.isSymbolicLink -> {
                        file.delete()
                        Os.symlink(entry.linkName, file.path)
                    }
                    // Hard links aren't allowed in app storage; copy the target instead.
                    entry.isLink -> {
                        val target = File(root, entry.linkName.removePrefix("./"))
                        if (target.isFile && !Files.isSymbolicLink(target.toPath())) {
                            target.copyTo(file, overwrite = true)
                        } else {
                            pendingLinks[file] = target
                        }
                    }
                    entry.isFile -> file.outputStream().use { tar.copyTo(it) }
                    else -> continue
                }
                if (!entry.isSymbolicLink) runCatching { Os.chmod(file.path, entry.mode and 0x1ff or 0x180) }
                if (++count % 500 == 0) {
                    report(Stage.Extract, context.resources.getQuantityString(R.plurals.linux_step_extracted, count, count), counter.count.toFloat() / total)
                }
            }
            resolveArchiveHardLinks(root, pendingLinks, ::checkCancelled)
            val buffer = ByteArray(1 shl 16)
            while (gzip.read(buffer) != -1) checkCancelled()
        }
    }

    private fun skipEntry(name: String) =
        name == "boot" ||
            name.startsWith("boot/") ||
            name.startsWith("usr/lib/firmware/") ||
            name.startsWith("usr/lib/modules/") ||
            name.startsWith("dev/")

    private fun configure() {
        val root = proot.rootfs
        File(root, "etc/resolv.conf").apply {
            delete()
            writeText(LinuxDns.resolvConf(emptyList(), null))
        }
        File(root, "etc/hosts").writeText("127.0.0.1 localhost\n::1 localhost\n")
        File(root, "etc/locale.conf").writeText("LANG=C.UTF-8\n")
        File(root, Mirrors.PATH).writeText(Mirrors.mirrorlist(Mirrors.ordered(Mirrors.country(context))))
        // pacman drops privileges and uses Landlock for downloads; neither works under proot.
        // Its low-speed timeout aborts big packages on slow phone connections, every retry.
        val conf = File(root, "etc/pacman.conf")
        conf.writeText(
            conf
                .readText()
                .replace(Regex("(?m)^(DownloadUser|CheckSpace|DisableSandbox|DisableDownloadTimeout|NoExtract)\\b.*\n"), "")
                .replaceFirst("[options]", "[options]\nDisableSandbox\nDisableDownloadTimeout\n$NO_EXTRACT"),
        )
    }

    /**
     * The image's /etc/machine-id is empty for systemd to fill at first boot, and the guest never boots: D-Bus
     * and what asks it for the machine's id called that invalid. An id that's there is kept.
     */
    private fun writeMachineId() {
        val file = File(proot.rootfs, "etc/machine-id")
        if (runCatching { file.readText() }.getOrDefault("").isBlank()) file.writeText(java.util.UUID.randomUUID().toString().replace("-", "") + "\n")
    }

    private fun compileKeymap() {
        guest(
            "xkbcli compile-keymap --layout us > /tmp/keymap.xkb || " +
                "/usr/lib/xkbcommon/xkbcli-compile-keymap --layout us > /tmp/keymap.xkb",
        )
        // Clients mmap the keymap and parse it as a C string.
        writeAtomically(proot.keymap, proot.hostFile("/tmp/keymap.xkb").readBytes() + 0)
    }

    /**
     * Streamed to disk and hashed on the way: the binary is ~36 MB, and holding it while a buffer
     * doubles needs more heap than small phones give an app (48 MB on a 2 GB Android 10 device).
     */
    private fun installCliamp() {
        val target = File(proot.rootfs, "usr/local/bin/cliamp")
        val tmp = File(target.parentFile, ".cliamp.download")
        val digest = MessageDigest.getInstance("SHA-256")
        val conn = openHttp(CLIAMP_URL, connectTimeout = 10_000, readTimeout = 20_000)
        try {
            conn.useCaches = false
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode} for $CLIAMP_URL")
            target.parentFile?.mkdirs()
            DigestInputStream(conn.inputStream, digest).use { input ->
                tmp.outputStream().use { out ->
                    input.copyTo(out, 1 shl 16)
                    out.fd.sync()
                }
            }
        } finally {
            conn.disconnect()
        }
        if (digest.digest().hex() != CLIAMP_SHA256) {
            tmp.delete()
            error(text(R.string.linux_error_cliamp_mismatch, CLIAMP_VERSION))
        }
        tmp.setExecutable(true, false)
        if (!tmp.renameTo(target)) {
            tmp.delete()
            error(text(R.string.linux_error_cant_replace, target))
        }
    }

    /**
     * Runs a pipeline, the smallest guest command that forks. Some custom ROM kernels (4.14, with Android's cgroup v2
     * freezer backported but not its follow-up, upstream 05b289263772) make every fork of a traced process restart
     * forever (#105), and the next step, pacman-key, would hang without a word. Such a phone gets an error naming the cause.
     */
    private fun checkForks() {
        val process = proot.process("echo forks | cat").start()
        val output = StringBuffer()
        val reader = thread(isDaemon = true) { runCatching { process.inputStream.bufferedReader().forEachLine { output.appendLine(it) } } }
        if (process.waitFor(FORK_CHECK_SECONDS, TimeUnit.SECONDS)) {
            reader.join(1_000)
            output.lines().forEach(log::add)
            check(process.exitValue() == 0 && "forks" in output) { text(R.string.linux_error_cant_run, process.exitValue()) }
            return
        }
        process.destroyForcibly()
        // The guest shell is proot's tracee and outlives a killed proot.
        proot.killAll()
        log.add("a guest command that starts another one didn't finish in $FORK_CHECK_SECONDS s (kernel ${System.getProperty("os.version")})")
        error(text(R.string.linux_error_kernel))
    }

    private fun text(
        @StringRes id: Int,
        vararg args: Any,
    ) = context.getString(id, *args)

    /**
     * A loader failure is not a network failure. Rebuild the guest loader cache and
     * SONAME links using the installed libraries, never replace the guest or its home.
     * If the actual ELF library is absent, stop with the complete loader diagnostic.
     */
    private fun ensurePacmanStarts() {
        val probe = "pacman --version"
        fun runProbe(): Pair<Int, String> {
            val diagnostic = ArrayDeque<String>()
            log.add("$ $probe")
            val code = proot.run(probe) { line ->
                if (diagnostic.size == 24) diagnostic.removeFirst()
                diagnostic.addLast(line)
                if (log.add(line)) report(stage, step)
            }
            return code to diagnostic.joinToString("\n")
        }
        val (code, diagnostic) = runProbe()
        if (code == 0) return
        if (code != 127 || !diagnostic.contains("error while loading shared libraries", ignoreCase = true)) {
            throw NoRetry("Pacman preflight (exit $code):\n$diagnostic")
        }
        checkCancelled()
        log.add("Pacman recovery: rebuilding guest library cache and SONAME links; user data preserved")
        val repair = proot.run("/usr/bin/ldconfig") { line ->
            if (log.add(line)) report(stage, step)
        }
        log.add("ldconfig exit: $repair")
        val (after, detail) = runProbe()
        if (after != 0) throw NoRetry(
            "Pacman recovery stopped (exit $after). Existing Linux and settings preserved.\n$diagnostic\n$detail",
        )
    }

    private fun guest(script: String) {
        log.add("$ $script")
        val diagnostic = ArrayDeque<String>()
        val code = proot.run(script) { line ->
            if (diagnostic.size == 24) diagnostic.removeFirst()
            diagnostic.addLast(line)
            if (log.add(line)) report(stage, step)
        }
        if (code == 127 && diagnostic.any { it.contains("error while loading shared libraries", ignoreCase = true) }) {
            throw NoRetry(text(R.string.linux_error_command, script.take(60), code) + "\n" + diagnostic.joinToString("\n"))
        }
        check(code == 0) { text(R.string.linux_error_command, script.take(60), code) }
    }
}

private val rootfsContentRange = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)")

internal fun rootfsResumeTotal(header: String?, offset: Long, length: Long): Long? {
    val range = rootfsContentRange.matchEntire(header.orEmpty()) ?: return null
    val first = range.groupValues[1].toLongOrNull() ?: return null
    val last = range.groupValues[2].toLongOrNull() ?: return null
    val total = range.groupValues[3].toLongOrNull() ?: return null
    return total.takeIf {
        offset > 0 && first == offset && last >= first && last == total - 1 &&
            (length < 0 || length == total - first)
    }
}

internal fun canPromoteRootfs(root: File): Boolean =
    Files.notExists(root.toPath(), NOFOLLOW_LINKS) ||
        (Files.isDirectory(root.toPath(), NOFOLLOW_LINKS) && root.list()?.isEmpty() == true)

internal fun rootfsExtracted(root: File): Boolean =
    Files.isDirectory(root.toPath(), NOFOLLOW_LINKS) &&
        Files.isRegularFile(File(root, ROOTFS_EXTRACTED).toPath(), NOFOLLOW_LINKS)

/** Forward hard links in tar archives must not silently disappear. Android app
 * storage uses copies, and unresolved or unsafe links abort before promotion.
 */
internal fun resolveArchiveHardLinks(root: File, links: MutableMap<File, File>, checkCancelled: () -> Unit = {}) {
    val rootPath = root.canonicalFile.toPath()
    while (links.isNotEmpty()) {
        var progressed = false
        val iterator = links.iterator()
        while (iterator.hasNext()) {
            checkCancelled()
            val (destination, source) = iterator.next()
            check(source.canonicalFile.toPath().startsWith(rootPath) &&
                destination.canonicalFile.toPath().startsWith(rootPath)) { "Archive hard link escapes rootfs" }
            if (!Files.isRegularFile(source.toPath(), NOFOLLOW_LINKS)) continue
            check(!Files.exists(destination.toPath(), NOFOLLOW_LINKS)) { "Archive hard link would overwrite a file: $destination" }
            destination.parentFile?.mkdirs()
            source.copyTo(destination)
            // Preserve the copied inode's access bits, including executable files.
            destination.setReadable(source.canRead(), true)
            destination.setWritable(source.canWrite(), true)
            destination.setExecutable(source.canExecute(), true)
            iterator.remove()
            progressed = true
        }
        check(progressed) { "Unresolved archive hard links: " + links.keys.take(5).joinToString { it.name } }
    }
}
