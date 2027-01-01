package dev.omalauncher.voice

import android.content.Context
import android.os.Handler
import android.net.Uri
import android.os.Looper
import android.text.format.Formatter
import android.util.Log
import androidx.annotation.MainThread
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.R
import dev.omalauncher.net.openHttp
import dev.omalauncher.widgets.lang.hex
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal class ModelFiles(
    private val tag: String,
    private val folder: String,
    private val parts: List<Part>,
    private val pref: String,
) {
    class Part(
        val name: String,
        val url: String,
        val size: Long,
        val sha256: String,
    )

    val size = parts.sumOf { it.size }

    fun dir(context: Context) = File(context.noBackupFilesDir, folder)

    private fun file(
        context: Context,
        part: Part,
    ) = File(dir(context), part.name)

    fun downloaded(context: Context) = parts.all { file(context, it).length() == it.size }

    fun remainingDownloadBytes(context: Context) = size - parts.sumOf { have(context, it) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var onState: MutableState<Boolean>? = null

    /** Compose: a write in snapshotFlow's read-only snapshot throws, and the first reader can be the drawer's. */
    internal fun onState(saved: () -> Boolean): MutableState<Boolean> = onState ?: synchronized(this) { onState ?: mutableStateOf(saved()).also { onState = it } }

    fun on(context: Context): Boolean = onState { prefs(context).getBoolean(pref, true) }.value

    fun setOn(
        context: Context,
        on: Boolean,
    ) {
        onState { on }.value = on
        prefs(context).edit().putBoolean(pref, on).apply()
    }

    fun used(context: Context) = on(context) && downloaded(context)

    var done by mutableLongStateOf(0L)
        private set

    var downloading by mutableStateOf(false)
        private set

    var checking by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var changes by mutableIntStateOf(0)
        private set

    @Volatile private var cancelled = false
    private var downloadOwner: Any? = null
    private val transferGate = SpeechTransferGate()
    private val integrityLock = Any()
    @Volatile private var transferActive = false
    @Volatile var contentRevision = 0L
        private set

    private fun cleanupImports(context: Context) {
        dir(context).listFiles()?.filter { it.isDirectory && it.name.startsWith(".import-") }?.forEach { it.deleteRecursively() }
    }

    private fun marker(context: Context) = File(dir(context), ".verified-supertonic")

    private fun markVerified(context: Context) {
        val target = marker(context)
        val stage = File(target.parentFile, target.name + ".part")
        stage.writeText(parts.joinToString("\n") { it.name + " " + it.sha256 })
        Files.move(stage.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun <T> withVerifiedFiles(context: Context, use: () -> T): T = synchronized(integrityLock) {
        check(!transferActive) { "Voice model transfer in progress" }
        cleanupImports(context)
        check(parts.all { part ->
            val actual = file(context, part)
            actual.isFile && actual.length() == part.size && sha256(actual, false) == part.sha256
        }) { "Voice model integrity check failed; import or repair from settings" }
        markVerified(context)
        use()
    }

    fun transferring() = transferActive

    private val main = Handler(Looper.getMainLooper())

    fun size(
        context: Context,
        bytes: Long,
    ): String = Formatter.formatShortFileSize(context, bytes)

    @MainThread
    fun download(context: Context, owner: Any? = null, repair: Boolean = false) {
        if (!transferGate.beginDownload()) return
        transferActive = true
        val app = context.applicationContext
        cancelled = false
        downloadOwner = owner
        error = null
        downloading = true
        done = parts.sumOf { have(app, it) }
        Thread({
            val failed =
                try {
                    if (repair) synchronized(integrityLock) {
                        cleanupImports(app)
                        marker(app).delete()
                    }
                    fetchAll(app, repair)
                    if (repair) synchronized(integrityLock) { markVerified(app) }
                    null
                } catch (e: Exception) {
                    if (!cancelled) Log.w(tag, "download failed", e)
                    e.message ?: e.toString()
                }
            main.post {
                downloadOwner = null
                if (transferGate.finishDownload()) {
                    startDelete(app)
                } else {
                    transferActive = false
                    downloading = false
                    changes++
                    if (!cancelled && failed == null) setOn(app, true) else if (!cancelled) error = failed
                }
            }
        }, "$tag-download").start()
    }

    @MainThread
    fun importLocalZip(context: Context, uri: Uri) {
        if (uri.scheme != "content" || uri.authority !in LOCAL_DOCUMENTS) {
            error = context.getString(R.string.senko_neural_import_local)
            return
        }
        if (!transferGate.beginDownload()) return
        transferActive = true
        val app = context.applicationContext
        cancelled = false
        downloadOwner = null
        error = null
        downloading = true
        checking = true
        done = 0L
        Thread({
            var stage: File? = null
            val failed = try {
                val destination = dir(app).apply { mkdirs() }
                synchronized(integrityLock) { cleanupImports(app) }
                if (destination.usableSpace < size + SPARE) throw IOException(app.getString(R.string.voice_parakeet_space, size(app, size)))
                val temp = Files.createTempDirectory(destination.toPath(), ".import-").toFile()
                stage = temp
                val specs = parts.map { VerifiedModelZip.Part(it.name, it.size, it.sha256) }
                var reported = 0L
                val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Local model file is unavailable")
                VerifiedModelZip.verify(input, specs, { part ->
                    File(temp, part.name).apply { parentFile?.mkdirs() }.outputStream()
                }, { cancelled }, { count ->
                    if (count - reported >= REPORT || count == size) {
                        reported = count
                        main.post { done = count }
                    }
                })
                checkCancelled()
                synchronized(integrityLock) {
                    marker(app).delete()
                    contentRevision++
                    for (part in parts) {
                        val target = file(app, part)
                        target.parentFile?.mkdirs()
                        Files.move(File(temp, part.name).toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    }
                    markVerified(app)
                }
                null
            } catch (e: Exception) {
                if (!cancelled) app.getString(R.string.senko_neural_import_failed) else null
            } finally {
                stage?.deleteRecursively()
            }
            main.post {
                checking = false
                if (transferGate.finishDownload()) startDelete(app)
                else {
                    transferActive = false
                    downloading = false
                    changes++
                    if (!cancelled) {
                        if (failed == null) setOn(app, true) else error = failed
                    }
                }
            }
        }, "$tag-local-import").start()
    }

    fun cancel() {
        cancelled = true
    }

    @MainThread
    fun cancelIfOwnedBy(owner: Any) {
        if (downloadOwner === owner) cancel()
    }

    @MainThread
    fun delete(context: Context) {
        val start = transferGate.requestDelete()
        cancel()
        error = null
        if (start) {
            transferActive = true
            downloading = true
            startDelete(context.applicationContext)
        }
    }

    private fun startDelete(context: Context) {
        val dir = dir(context)
        Thread({
            val failure = runCatching {
                synchronized(integrityLock) {
                    contentRevision++
                    check(!dir.exists() || dir.deleteRecursively()) { "Could not remove model files." }
                }
            }.exceptionOrNull()
            main.post {
                transferGate.finishDelete()
                transferActive = false
                downloading = false
                checking = false
                done = parts.sumOf { have(context, it) }
                changes++
                error = failure?.localizedMessage
            }
        }, "$tag-delete").start()
    }

    private fun have(
        context: Context,
        part: Part,
    ): Long {
        val f = file(context, part)
        return if (f.length() == part.size) part.size else File(f.path + PARTIAL).length().takeIf { it <= part.size } ?: 0L
    }

    private fun fetchAll(context: Context, repair: Boolean = false) {
        val missing = remainingDownloadBytes(context)
        val free = dir(context).apply { mkdirs() }.usableSpace
        if (free < missing + SPARE) throw IOException(context.getString(R.string.voice_parakeet_space, size(context, missing)))
        var before = 0L
        for (part in parts) {
            checkCancelled()
            val start = before
            fetch(context, part, repair) { n -> main.post { done = start + n } }
            before += part.size
        }
    }

    private fun fetch(
        context: Context,
        part: Part,
        repair: Boolean,
        progress: (Long) -> Unit,
    ) {
        checkCancelled()
        val target = file(context, part)
        if (target.length() == part.size && (!repair || sha256(target) == part.sha256)) return progress(part.size)
        target.parentFile?.mkdirs()
        val partial = File(target.path + PARTIAL)
        var have = partial.length()
        if (have > part.size) {
            partial.delete()
            have = 0
        }
        if (have < part.size) {
            val c = openHttp(part.url, readTimeout = 30_000)
            try {
                c.useCaches = false
                c.setRequestProperty("Accept-Encoding", "identity")
                if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                when (val code = c.responseCode) {
                    200 -> have = 0
                    206 -> if (!speechContentRangeMatches(c.getHeaderField("Content-Range"), have, part.size)) {
                        throw IOException("Unexpected model download range.")
                    }
                    else -> throw IOException("HTTP $code")
                }
                FileOutputStream(partial, have > 0).use { out ->
                    c.inputStream.use { input ->
                        val buffer = ByteArray(256 * 1024)
                        var reported = have
                        while (true) {
                            checkCancelled()
                            val n = input.read(buffer)
                            if (n < 0) break
                            checkCancelled()
                            if (!speechChunkFits(have, n, part.size)) throw IOException("Model download exceeds expected size.")
                            out.write(buffer, 0, n)
                            have += n
                            if (have - reported >= REPORT) {
                                reported = have
                                progress(have)
                            }
                        }
                    }
                }
            } finally {
                c.disconnect()
            }
        }
        checkCancelled()
        progress(have)
        if (partial.length() != part.size) throw IOException("Model transfer incomplete. Retry to resume.")
        main.post { checking = true }
        val sound =
            try {
                sha256(partial) == part.sha256
            } finally {
                main.post { checking = false }
            }
        checkCancelled()
        if (!sound) {
            partial.delete()
            throw IOException(context.getString(R.string.voice_parakeet_damaged))
        }
        synchronized(integrityLock) {
            if (folder == "tts") marker(context).delete()
            if (!partial.renameTo(target)) throw IOException("can't rename $partial")
            contentRevision++
        }
    }

    private fun checkCancelled() {
        if (cancelled) throw IOException("cancelled")
    }

    private fun sha256(file: File, honourTransferCancellation: Boolean = true): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                if (honourTransferCancellation) checkCancelled()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().hex()
    }

    private companion object {
        const val PREFS = "speech"
        const val PARTIAL = ".part"
        const val REPORT = 1024 * 1024L
        const val SPARE = 200 * 1024 * 1024L
        val LOCAL_DOCUMENTS = setOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents")
    }
}

internal fun speechContentRangeMatches(header: String?, offset: Long, total: Long): Boolean =
    offset in 0 until total && header == "bytes $offset-${total - 1}/$total"

internal fun speechChunkFits(have: Long, count: Int, total: Long): Boolean =
    have in 0..total && count >= 0 && count.toLong() <= total - have

internal class SpeechTransferGate {
    private enum class State { Idle, Downloading, DeletePending, Deleting }
    private var state = State.Idle

    fun beginDownload(): Boolean {
        if (state != State.Idle) return false
        state = State.Downloading
        return true
    }

    fun requestDelete(): Boolean = when (state) {
        State.Idle -> { state = State.Deleting; true }
        State.Downloading -> { state = State.DeletePending; false }
        State.DeletePending, State.Deleting -> false
    }

    fun finishDownload(): Boolean = when (state) {
        State.Downloading -> { state = State.Idle; false }
        State.DeletePending -> { state = State.Deleting; true }
        else -> error("No active speech download.")
    }

    fun finishDelete() {
        check(state == State.Deleting)
        state = State.Idle
    }
}
