package dev.omalauncher.craka

import android.content.Context
import android.net.Uri
import android.os.StatFs
import dev.omalauncher.linux.Proot
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val CORE_LLAMA_ENDPOINT = "http://127.0.0.1:17483/v1"
internal const val LEGACY_MODEL_ID = "qwen2.5-coder-1.5b"
internal const val CORE_MODEL_HOME = ".local/share/craka-ai"
internal const val CORE_ENGINE_DIR = "llama-b12969"
internal const val CORE_GIB = 1024L * 1024L * 1024L

internal data class CoreModel(
    val id: String,
    val name: String,
    val quant: String,
    val bytes: Long,
    val sha256: String,
    val url: String? = null,
) {
    val experimental get() = id == "qwen3.5-9b"
    val imported get() = id.startsWith("gguf-")
    val fileName get() = if (id == LEGACY_MODEL_ID) "model.gguf" else "$id.gguf"
}

internal val coreCatalog = listOf(
    CoreModel("qwen3.5-0.8b", "Qwen3.5-0.8B", "Q4_0", 563036064,
        "57d1997790d1744fba5b40a7317df71ea5e2acee28c47e78f0cce39c0703f8cf",
        "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/1c0b5292de5ccd62235595d1557c0d70d46c3d9d/Qwen3.5-0.8B-Q4_0.gguf"),
    CoreModel("qwen3.5-2b", "Qwen3.5-2B", "Q4_K_M", 1280835840,
        "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
        "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf"),
    CoreModel("qwen3.5-4b", "Qwen3.5-4B", "Q4_K_M", 3032091584,
        "217002fa8008ef4fc6d548353a3aebef055a96e6ff8e0e2c0953ef8254a89c14",
        "https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF/resolve/8d43d974efc48399cb58957ad49c8b26bf5a109c/Qwen3.5-4B-Q4_K_M.gguf"),
    CoreModel("qwen3.5-9b", "Qwen3.5-9B", "Q4_K_M", 5680522464,
        "03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8",
        "https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/3885219b6810b007914f3a7950a8d1b469d598a5/Qwen3.5-9B-Q4_K_M.gguf"),
    CoreModel(LEGACY_MODEL_ID, "Qwen2.5-Coder-1.5B", "Q4_K_M", 1117320768,
        "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046",
        "https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/f86cb2c1fa58255f8052cc32aeede1b7482d4361/qwen2.5-coder-1.5b-instruct-q4_k_m.gguf"),
)

internal fun modelDir(proot: Proot): File {
    val folder = File(proot.home, CORE_MODEL_HOME)
    check(folder.canonicalPath.startsWith(proot.home.canonicalPath + File.separator))
    return folder
}

internal fun isCoreGguf(file: File): Boolean =
    Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) &&
        file.inputStream().use { it.readBoundedBytes(4).contentEquals(byteArrayOf(71, 71, 85, 70)) }

internal fun CoreModel.installed(proot: Proot): Boolean = runCatching {
    val file = File(modelDir(proot), fileName)
    file.length() == bytes && isCoreGguf(file)
}.getOrDefault(false)

internal object CoreModels {
    private val transfer = Mutex()

    fun all(context: Context): List<CoreModel> = coreCatalog + imports(context)

    private fun imports(context: Context): List<CoreModel> = runCatching {
        val array = JSONArray(prefs(context).getString("imports", "[]"))
        List(array.length().coerceAtMost(24)) { index ->
            val item = array.getJSONObject(index)
            CoreModel(item.getString("id"), item.getString("name"), "GGUF", item.getLong("size"), item.getString("sha256"))
        }.filter { it.id.matches(Regex("gguf-[0-9a-f]{24}")) && it.bytes in 4..20 * CORE_GIB }
    }.getOrDefault(emptyList())

    private fun prefs(context: Context) = context.getSharedPreferences("craka-core-models", Context.MODE_PRIVATE)

    private fun saveImports(context: Context, models: List<CoreModel>) {
        val json = JSONArray(models.map {
            JSONObject().put("id", it.id).put("name", it.name).put("size", it.bytes).put("sha256", it.sha256)
        })
        check(prefs(context).edit().putString("imports", json.toString()).commit())
    }

    suspend fun download(proot: Proot, model: CoreModel, progress: (Long, Long) -> Unit) =
        transfer.withLock {
            withContext(Dispatchers.IO) {
                val job = currentCoroutineContext()
                if (model.installed(proot)) return@withContext
                val folder = modelDir(proot)
                check(folder.isDirectory || folder.mkdirs())
                val destination = File(folder, model.fileName)
                val part = File(folder, model.fileName + ".part")
                checkReplaceable(destination)
                checkReplaceable(part)
                val present = part.length().takeIf { it <= model.bytes } ?: 0L
                val free = StatFs(folder.path).availableBytes
                check(hasModelSpace(free, model.bytes, present)) { "Insufficient space to install ${model.name}." }
                if (present < model.bytes) {
                    var offset = present
                    val connection = downloadConnection(requireNotNull(model.url), offset)
                    try {
                        when (val status = connection.responseCode) {
                            200 -> offset = 0
                            206 -> check(matchesContentRange(connection.getHeaderField("Content-Range"), offset, model.bytes)) {
                                "The model server returned an unexpected byte range."
                            }
                            else -> throw IOException("Model download: HTTP $status")
                        }
                        connection.inputStream.use { input ->
                            FileOutputStream(part, offset > 0).use { output ->
                                val size = copyModel(input, output, job, offset, model.bytes) {
                                    progress(it, model.bytes)
                                }
                                check(size == model.bytes) { "Model transfer incomplete. Retry to resume." }
                                output.fd.sync()
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }
                }
                job.ensureActive()
                progress(model.bytes, model.bytes)
                val verified = part.length() == model.bytes && isCoreGguf(part) && sha256(part, job) == model.sha256
                job.ensureActive()
                if (!verified) {
                    Files.deleteIfExists(part.toPath())
                    throw IOException("Model SHA-256 verification failed. Download it again.")
                }
                Files.move(part.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                Unit
            }
        }

    suspend fun import(context: Context, proot: Proot, uri: Uri): CoreModel = transfer.withLock {
        withContext(Dispatchers.IO) {
            val existing = imports(context)
            check(existing.size < 24)
            val folder = modelDir(proot)
            check(folder.isDirectory || folder.mkdirs())
            val temporary = File.createTempFile("gguf-import-", ".part", folder)
            try {
                val job = currentCoroutineContext()
                val remaining = (StatFs(folder.path).availableBytes - (CORE_GIB / 4)).coerceAtMost(20 * CORE_GIB)
                val size = requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    temporary.outputStream().use { copyModel(input, it, job, 0, remaining) {} }
                }
                check(isCoreGguf(temporary)) { "Expected a GGUF file." }
                val hash = sha256(temporary, job)
                existing.firstOrNull { it.sha256 == hash && it.installed(proot) }?.let { return@withContext it }
                val label = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                val id = "gguf-" + UUID.randomUUID().toString().replace("-", "").take(24)
                val model = CoreModel(id, label.orEmpty().filterNot(Char::isISOControl).take(100).ifBlank { id }, "GGUF", size, hash)
                val destination = File(folder, model.fileName)
                job.ensureActive()
                Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
                try {
                    saveImports(context, existing + model)
                } catch (e: Exception) {
                    Files.deleteIfExists(destination.toPath())
                    throw e
                }
                model
            } finally {
                Files.deleteIfExists(temporary.toPath())
            }
        }
    }

    suspend fun remove(context: Context, proot: Proot, model: CoreModel) = transfer.withLock {
        CoreInference.withModelRemoval(model.id) {
            val dir = modelDir(proot)
            Files.deleteIfExists(File(dir, model.fileName).toPath())
            Files.deleteIfExists(File(dir, model.fileName + ".part").toPath())
            if (model.imported) saveImports(context, imports(context).filterNot { it.id == model.id })
            Unit
        }
    }
}

internal fun hasModelSpace(free: Long, expected: Long, partial: Long): Boolean =
    expected > 0 && partial in 0..expected && free >= expected - partial + CORE_GIB / 4

internal fun matchesContentRange(header: String?, offset: Long, total: Long): Boolean =
    offset in 0 until total && header == "bytes $offset-${total - 1}/$total"

private fun checkReplaceable(file: File) {
    check(!Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS) || Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
}

private fun downloadConnection(url: String, offset: Long): HttpURLConnection {
    var uri = URI(url)
    repeat(8) {
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null)
        val connection = uri.toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept-Encoding", "identity")
        if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
        try {
            if (connection.responseCode !in setOf(301, 302, 303, 307, 308)) return connection
            uri = uri.resolve(requireNotNull(connection.getHeaderField("Location")))
        } catch (e: Exception) {
            connection.disconnect()
            throw e
        }
        connection.disconnect()
    }
    throw IOException("Too many model download redirects.")
}

internal fun copyModel(
    input: InputStream,
    output: java.io.OutputStream,
    job: CoroutineContext,
    offset: Long,
    limit: Long,
    progress: (Long) -> Unit,
): Long {
    require(offset in 0..limit)
    val buffer = ByteArray(128 * 1024)
    var size = offset
    var reported = offset - 8 * 1024 * 1024
    while (true) {
        job.ensureActive()
        val count = input.read(buffer)
        job.ensureActive()
        if (count < 0) break
        check(count.toLong() <= limit - size) { "Model file exceeds the available size." }
        output.write(buffer, 0, count)
        size += count
        if (size - reported >= 8 * 1024 * 1024) {
            reported = size
            progress(size)
        }
    }
    return size
}

private fun sha256(file: File, job: CoroutineContext): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(128 * 1024)
        while (true) {
            job.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
