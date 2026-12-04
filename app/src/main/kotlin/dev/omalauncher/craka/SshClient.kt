package dev.omalauncher.craka

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.UserInfo
import dev.omalauncher.terminal.TerminalConnection
import dev.omalauncher.terminal.Vt
import dev.omalauncher.terminal.VtEvent
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread

internal fun connectSsh(profile: ServerProfile, secret: ServerSecret): Session {
    require(profile.connectable)
    val jsch = JSch().apply { hostKeyRepository = PinnedHostKey(profile.fingerprint) }
    if (secret.privateKey.isNotBlank()) {
        val key = secret.privateKey.trim().plus("\n").encodeToByteArray()
        val pass = secret.passphrase.takeIf(String::isNotEmpty)?.encodeToByteArray()
        try {
            jsch.addIdentity(profile.id, key, null, pass)
        } finally {
            key.fill(0)
            pass?.fill(0)
        }
    }
    val session = jsch.getSession(profile.user, profile.host, profile.port.toInt())
    session.setConfig("StrictHostKeyChecking", "yes")
    session.setConfig("PreferredAuthentications", if (secret.privateKey.isBlank()) "password" else "publickey")
    if (secret.privateKey.isBlank()) session.setPassword(secret.passphrase)
    session.setServerAliveInterval(15000)
    session.setServerAliveCountMax(2)
    try {
        session.connect(10000)
        return session
    } catch (e: Exception) {
        session.disconnect()
        throw e
    } finally {
        session.setPassword(null as String?)
    }
}

private class PinnedHostKey(private val expected: String) : HostKeyRepository {
    override fun check(host: String, key: ByteArray): Int =
        if (sha256Fingerprint(key) == expected) HostKeyRepository.OK else HostKeyRepository.CHANGED
    override fun add(hostkey: HostKey?, ui: UserInfo?) = Unit
    override fun remove(host: String?, type: String?) = Unit
    override fun remove(host: String?, type: String?, key: ByteArray?) = Unit
    override fun getKnownHostsRepositoryID(): String = "CRAKA"
    override fun getHostKey(): Array<HostKey> = emptyArray()
    override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
}

internal class RemoteTerminal(
    private val session: Session,
    private val shell: ChannelShell,
    private val disconnected: () -> Unit,
) : TerminalConnection, Closeable {
    override val vt = Vt(80, 24)
    @Volatile override var onOutput: () -> Unit = {}
    @Volatile override var onEvent: (VtEvent) -> Unit = {}
    private val outbound = LinkedBlockingQueue<ShellRequest>(256)
    private val out = shell.outputStream
    private val input = shell.inputStream
    @Volatile private var open = true

    init {
        try {
            shell.setPtyType("xterm-256color")
            shell.connect(10000)
        } catch (e: Exception) {
            vt.close()
            session.disconnect()
            throw e
        }
        thread(isDaemon = true, name = "craka-ssh-input") {
            try {
                while (open) {
                    when (val next = outbound.take()) {
                        is ShellRequest.Bytes -> {
                            out.write(next.data)
                            out.flush()
                        }
                        is ShellRequest.Grid -> shell.setPtySize(next.cols, next.rows, next.width, next.height)
                        ShellRequest.Stop -> break
                    }
                }
            } catch (_: Exception) {
                shell.disconnect()
            }
        }
        thread(isDaemon = true, name = "craka-ssh-output") {
            val buffer = ByteArray(16384)
            try {
                while (open) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    val tags = vt.write(buffer, count)
                    if (tags and Vt.REPLIES != 0) vt.replies()?.let(::send)
                    if (tags and Vt.EVENTS != 0) vt.events().forEach(onEvent)
                    onOutput()
                }
            } catch (_: Exception) {
                Unit
            } finally {
                if (open) disconnected()
                disconnect()
            }
        }
    }

    override fun send(bytes: ByteArray): Boolean = open && bytes.isNotEmpty() && outbound.offer(ShellRequest.Bytes(bytes))

    override fun resize(cols: Int, rows: Int, cellWidth: Int, cellHeight: Int) {
        vt.resize(cols, rows, cellWidth, cellHeight)
        if (open) outbound.offer(ShellRequest.Grid(cols, rows, cols * cellWidth, rows * cellHeight))
    }

    @Synchronized
    private fun disconnect() {
        if (!open) return
        open = false
        outbound.clear()
        outbound.offer(ShellRequest.Stop)
        session.disconnect()
    }

    override fun close() {
        disconnect()
        vt.close()
    }
}

private sealed interface ShellRequest {
    data class Bytes(val data: ByteArray) : ShellRequest
    data class Grid(val cols: Int, val rows: Int, val width: Int, val height: Int) : ShellRequest
    data object Stop : ShellRequest
}

internal data class RemoteEntry(val name: String, val isDirectory: Boolean, val size: Long, val modified: Int)
internal data class RemoteText(val path: String, val text: String, val original: ByteArray)

internal class SftpConnection(private val session: Session) : Closeable {
    private val channel = (session.openChannel("sftp") as ChannelSftp).apply { connect(10000) }

    fun realPath(path: String): String = channel.realpath(path)

    fun list(directory: String): List<RemoteEntry> = channel.ls(literal(directory))
        .filter { it.filename != "." && it.filename != ".." }
        .map { RemoteEntry(it.filename, it.attrs.isDir, it.attrs.size, it.attrs.mTime) }
        .sortedWith(compareBy<RemoteEntry> { !it.isDirectory }.thenBy { it.name.lowercase() })

    fun upload(input: InputStream, target: String) {
        requireAbsent(target)
        stagedWrite(input, target)
    }

    fun download(source: String, output: OutputStream) = channel.get(literal(source), output)

    fun makeDirectory(path: String) = channel.mkdir(path)

    fun move(source: String, target: String) {
        requireAbsent(target)
        channel.rename(literal(source), literal(target))
    }

    fun copy(source: String, target: String, cache: File) {
        val temporary = File.createTempFile("craka-sftp-", ".copy", cache)
        try {
            temporary.outputStream().use { download(source, it) }
            temporary.inputStream().use { upload(it, target) }
        } finally {
            temporary.delete()
        }
    }

    fun readText(path: String): RemoteText {
        val bytes = readBounded(path)
        if (0.toByte() in bytes) throw SftpUiException(dev.omalauncher.R.string.craka_file_limit)
        val text = runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrElse { throw SftpUiException(dev.omalauncher.R.string.craka_file_limit) }
        return RemoteText(path, text, bytes)
    }

    fun saveText(file: RemoteText, text: String) {
        val edited = text.encodeToByteArray()
        if (edited.size > EDIT_LIMIT) throw SftpUiException(dev.omalauncher.R.string.craka_file_limit)
        if (!readBounded(file.path).contentEquals(file.original)) {
            throw SftpUiException(dev.omalauncher.R.string.craka_file_changed)
        }
        val attrs = channel.lstat(literal(file.path))
        if (attrs.isLink || attrs.isDir) throw SftpUiException(dev.omalauncher.R.string.craka_file_changed)
        stagedWrite(edited.inputStream(), file.path, attrs.permissions and 511, file.original)
    }

    private fun readBounded(path: String): ByteArray = channel.get(literal(path)).use {
        it.readBoundedBytes(EDIT_LIMIT + 1).also { bytes ->
            if (bytes.size > EDIT_LIMIT) throw SftpUiException(dev.omalauncher.R.string.craka_file_limit)
        }
    }

    private fun stagedWrite(input: InputStream, target: String, mode: Int? = null, expected: ByteArray? = null) {
        val parent = target.substringBeforeLast('/')
        val temporary = parent + "/.craka-" + UUID.randomUUID().toString()
        try {
            channel.put(input, literal(temporary))
            if (mode != null) channel.chmod(mode, literal(temporary))
            if (expected == null) {
                requireAbsent(target)
                channel.rename(literal(temporary), literal(target))
            } else {
                if (!readBounded(target).contentEquals(expected)) {
                    throw SftpUiException(dev.omalauncher.R.string.craka_file_changed)
                }
                replace(temporary, target)
            }
        } finally {
            runCatching { channel.rm(literal(temporary)) }
        }
    }

    private fun replace(staged: String, destination: String) {
        if (channel.getExtension("posix-rename@openssh.com") == "1") {
            channel.rename(literal(staged), literal(destination))
            return
        }
        val backup = destination.substringBeforeLast('/') + "/.craka-backup-" + UUID.randomUUID().toString()
        channel.rename(literal(destination), literal(backup))
        try {
            channel.rename(literal(staged), literal(destination))
        } catch (failure: Exception) {
            runCatching { channel.rename(literal(backup), literal(destination)) }
                .exceptionOrNull()?.let { restore -> failure.addSuppressed(restore) }
            throw failure
        }
        runCatching { channel.rm(literal(backup)) }
    }

    private fun requireAbsent(path: String) {
        try {
            channel.lstat(literal(path))
        } catch (e: SftpException) {
            if (e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE) return
            throw e
        }
        throw SftpUiException(dev.omalauncher.R.string.craka_exists)
    }

    override fun close() = session.disconnect()

    private companion object {
        const val EDIT_LIMIT = 1024 * 1024
        fun literal(path: String) = buildString {
            path.forEach {
                if (it == '\\' || it == '*' || it == '?') append('\\')
                append(it)
            }
        }
    }
}

internal class SftpUiException(val resource: Int) : Exception()

internal fun childPath(directory: String, value: String): String {
    val entered = value.trim()
    require(entered.isNotEmpty() && !entered.endsWith('/') && entered.none(Char::isISOControl))
    require(entered.substringAfterLast('/') !in setOf(".", ".."))
    return if (entered.startsWith("/")) entered else directory.trimEnd('/') + "/" + entered
}

internal fun openRemoteTerminal(profile: ServerProfile, secret: ServerSecret, onDisconnect: () -> Unit): RemoteTerminal {
    val session = connectSsh(profile, secret)
    try {
        return RemoteTerminal(session, session.openChannel("shell") as ChannelShell, onDisconnect)
    } catch (e: Exception) {
        session.disconnect()
        throw e
    }
}
