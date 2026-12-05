package dev.omalauncher.craka

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import dev.omalauncher.Runtime
import dev.omalauncher.linux.shellQuote
import java.io.BufferedReader
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal enum class CoreProfile { Eco, Balanced, Performance }

internal data class CoreDevice(
    val available: Long,
    val total: Long,
    val lowMemory: Boolean,
    val thermal: Int,
    val battery: Int,
    val charging: Boolean,
    val saver: Boolean,
    val cpus: Int,
)

internal data class CoreBudget(val threads: Int, val context: Int)

internal fun coreDevice(context: Context): CoreDevice {
    val memory = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
    val power = context.getSystemService(PowerManager::class.java)
    val battery = context.getSystemService(BatteryManager::class.java)
    return CoreDevice(
        memory.availMem, memory.totalMem, memory.lowMemory, power.currentThermalStatus,
        battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY), battery.isCharging,
        power.isPowerSaveMode, java.lang.Runtime.getRuntime().availableProcessors(),
    )
}

internal fun coreInferenceAllowed(device: CoreDevice): Boolean =
    !device.lowMemory && device.thermal < PowerManager.THERMAL_STATUS_SEVERE &&
        (device.charging || device.battery !in 0..10)

internal fun coreBudget(device: CoreDevice, bytes: Long, profile: CoreProfile): CoreBudget? {
    if (!coreInferenceAllowed(device)) return null
    if (device.available < bytes + CORE_GIB * 5 / 4) return null
    val reduced = device.saver || device.thermal >= PowerManager.THERMAL_STATUS_MODERATE ||
        !device.charging && device.battery in 11..22 || profile == CoreProfile.Eco
    val limit = if (reduced) 2 else if (profile == CoreProfile.Performance) 6 else 4
    val context = if (reduced || device.available < bytes + 2 * CORE_GIB) 4096 else 8192
    return CoreBudget(device.cpus.coerceIn(1, limit), context)
}

internal fun coreProfile(context: Context): CoreProfile = CoreProfile.entries.firstOrNull {
    it.name == context.getSharedPreferences("craka-core", Context.MODE_PRIVATE).getString("power", null)
} ?: CoreProfile.Balanced

internal fun validatePrivateModelEndpoint(endpoint: URI) {
    val addresses = java.net.InetAddress.getAllByName(endpoint.host.removePrefix("[").removeSuffix("]"))
    require(addresses.isNotEmpty() && addresses.all {
        val raw = it.address
        it.isSiteLocalAddress || it.isLoopbackAddress ||
            raw.size == 4 && raw[0].toInt() and 255 == 100 && raw[1].toInt() and 192 == 64 ||
            raw.size == 16 && raw[0].toInt() and 254 == 252
    }) { "Choose a loopback, LAN, or private VPN endpoint." }
}

internal data class CoreSample(
    val model: String, val local: Boolean, val firstMs: Long?, val elapsedMs: Long,
    val inputTokens: Int?, val outputTokens: Int?, val tokensPerSecond: Double?,
)

internal object CoreInference {
    internal val queue = MutableStateFlow(0)
    internal val samples = MutableStateFlow<List<CoreSample>>(emptyList())
    private val lock = Mutex()

    suspend fun complete(
        runtime: Runtime,
        context: Context,
        settings: ModelSettings,
        messages: List<Message>,
        maxTokens: Int = 1536,
        delta: ((String) -> Unit)? = null,
    ): String {
        queue.update { it + 1 }
        try {
            return lock.withLock {
                val endpoint = requireNotNull(settings.uri())
                withContext(Dispatchers.IO) { validatePrivateModelEndpoint(endpoint) }
                try {
                    val secret = if (settings.onPhone) CorePhoneEngine.connect(runtime, context, settings.model) else null
                    completeOnEndpoint(settings, messages, secret, maxTokens, delta)
                } finally {
                    if (settings.onPhone) withContext(NonCancellable) { CorePhoneEngine.idle() }
                }
            }
        } finally {
            queue.update { it - 1 }
        }
    }

    suspend fun projectConnection(runtime: Runtime, context: Context, settings: ModelSettings): String? = lock.withLock {
        withContext(Dispatchers.IO) { validatePrivateModelEndpoint(requireNotNull(settings.uri())) }
        if (settings.onPhone) CorePhoneEngine.connect(runtime, context, settings.model, project = true) else null
    }

    suspend fun unloadPhone() = lock.withLock { CorePhoneEngine.unload() }

    suspend fun <T> withModelRemoval(modelId: String, remove: () -> T): T = lock.withLock {
        CorePhoneEngine.unload(modelId)
        withContext(Dispatchers.IO) { remove() }
    }

    private suspend fun completeOnEndpoint(
        settings: ModelSettings, messages: List<Message>, token: String?, maxTokens: Int, delta: ((String) -> Unit)?,
    ): String = exchange(URI(settings.endpoint + "/chat/completions")) { connection, job ->
        val start = SystemClock.elapsedRealtime()
        var first: Long? = null
        val body = JSONObject().put("model", settings.model)
            .put("stream", delta != null).put("max_tokens", maxTokens.coerceIn(1, 2600))
            .put("messages", JSONArray(messages.map(Message::json)))
        if (settings.onPhone) body.put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
        if (settings.onPhone && delta != null) body.put("stream_options", JSONObject().put("include_usage", true))
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
        val payload = body.toString().encodeToByteArray()
        connection.setFixedLengthStreamingMode(payload.size)
        connection.outputStream.use { it.write(payload) }
        val status = connection.responseCode
        if (status !in 200..299) {
            val info = connection.errorStream?.use { it.readBoundedBytes(12_000) }?.decodeToString().orEmpty()
            if (status in setOf(400, 413, 422) && (info.contains("context", true) || info.contains("too many tokens", true))) {
                throw ContextLimit()
            }
            throw IOException("Model request: HTTP $status")
        }
        var usage: JSONObject? = null
        var timing: JSONObject? = null
        val streaming = connection.contentType.orEmpty().contains("text/event-stream", true)
        val answer = if (streaming) {
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                readModelSse(reader, job) { event, piece ->
                    event.optJSONObject("usage")?.let { usage = it }
                    event.optJSONObject("timings")?.let { timing = it }
                    if (piece.isNotEmpty()) {
                        if (first == null) first = SystemClock.elapsedRealtime() - start
                        delta?.invoke(piece)
                    }
                }
            }
        } else {
            val result = connection.inputStream.use { JSONObject(it.readBoundedBytes(1024 * 1024).decodeToString()) }
            usage = result.optJSONObject("usage")
            timing = result.optJSONObject("timings")
            result.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content").trim()
        }
        job.ensureActive()
        check(answer.isNotBlank()) { "The model returned no visible text." }
        val sample = CoreSample(
            settings.model, settings.onPhone, first, SystemClock.elapsedRealtime() - start,
            usage?.optInt("prompt_tokens", -1)?.takeIf { it >= 0 },
            usage?.optInt("completion_tokens", -1)?.takeIf { it >= 0 },
            timing?.optDouble("predicted_per_second")?.takeIf { it.isFinite() && it >= 0 },
        )
        samples.update { (listOf(sample) + it).take(16) }
        answer
    }

    suspend fun discover(rawEndpoint: String): List<String> {
        val settings = ModelSettings(rawEndpoint.trim().trimEnd('/'), "probe")
        val endpoint = requireNotNull(settings.uri())
        withContext(Dispatchers.IO) { validatePrivateModelEndpoint(endpoint) }
        return exchange(URI(settings.endpoint + "/models")) { conn, _ ->
            conn.readTimeout = 8000
            if (conn.responseCode !in 200..299) throw IOException("Models endpoint: HTTP ${conn.responseCode}")
            val data = conn.inputStream.use { JSONObject(it.readBoundedBytes(256 * 1024).decodeToString()).getJSONArray("data") }
            (0 until minOf(data.length(), 100)).mapNotNull { data.optJSONObject(it)?.optString("id") }
                .filter { ModelSettings(settings.endpoint, it).uri() != null }.distinct()
        }
    }
}

internal class ContextLimit : IOException()

internal fun readModelSse(
    reader: BufferedReader,
    job: CoroutineContext,
    onEvent: (JSONObject, String) -> Unit,
): String {
    val result = StringBuilder()
    var total = 0
    var ended = false
    var finishSeen = false
    val line = StringBuilder()
    while (true) {
        job.ensureActive()
        val char = reader.read()
        job.ensureActive()
        if (char == -1) break
        check(++total <= 4 * 1024 * 1024) { "Streaming response is too large." }
        if (char != 10) {
            if (char != 13) line.append(char.toChar())
            check(line.length <= 256 * 1024) { "Streaming event is too large." }
            continue
        }
        val text = line.toString()
        line.setLength(0)
        if (!text.startsWith("data:")) continue
        val payload = text.substring(5).trimStart()
        if (payload == "[DONE]") { ended = true; break }
        val event = JSONObject(payload)
        val choice = event.optJSONArray("choices")?.optJSONObject(0)
        if (choice?.optString("finish_reason").orEmpty().let { it.isNotBlank() && it != "null" }) finishSeen = true
        val piece = choice?.optJSONObject("delta")?.optString("content").orEmpty()
        if (piece != "null") result.append(piece)
        check(result.length <= 100_000) { "Model response exceeds the console limit." }
        onEvent(event, piece.takeUnless { it == "null" }.orEmpty())
    }
    if (!ended && !finishSeen) throw IOException("Model stream closed before completion.")
    return result.toString().trim()
}

private suspend fun <T> exchange(
    uri: URI,
    block: (HttpURLConnection, CoroutineContext) -> T,
): T = coroutineScope {
    val active = AtomicReference<HttpURLConnection?>()
    val worker = async(Dispatchers.IO) {
        val conn = uri.toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 6500
        conn.readTimeout = 90_000
        conn.setRequestProperty("Connection", "close")
        active.set(conn)
        try {
            currentCoroutineContext().ensureActive()
            block(conn, currentCoroutineContext())
        } finally {
            active.compareAndSet(conn, null)
            conn.disconnect()
        }
    }
    try {
        worker.await()
    } finally {
        active.getAndSet(null)?.disconnect()
    }
}

internal object CorePhoneEngine {
    val loaded = MutableStateFlow<String?>(null)
    private data class Server(val id: String, val token: String, val process: Process)
    private val gate = Mutex()
    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: Server? = null
    private var reap: Job? = null
    private var projectModel: String? = null

    suspend fun connect(runtime: Runtime, context: Context, modelId: String, project: Boolean = false): String = gate.withLock {
        withContext(Dispatchers.IO) {
            check(runtime.linuxRunning) { "Start Arch Linux before using an on-device model." }
            val model = CoreModels.all(context).singleOrNull { it.id == modelId }
                ?: throw IOException("On-device model is unavailable.")
            check(model.installed(runtime.proot)) { "Install ${model.name} in AI Models." }
            server?.takeIf { it.id == modelId && it.process.isAlive }?.let {
                if (!coreInferenceAllowed(coreDevice(context))) {
                    if (projectModel == null) stopNow()
                    throw IOException("On-device inference is paused due to memory, temperature, or battery.")
                }
                reap?.cancel()
                if (project) projectModel = modelId
                return@withContext it.token
            }
            check(projectModel == null || server?.process?.isAlive != true) {
                "Stop the project model in AI Models before loading another model."
            }
            stopNow()
            val budget = coreBudget(coreDevice(context), model.bytes, coreProfile(context))
                ?: throw IOException("On-device inference is paused due to memory, temperature, or battery.")
            installCoreEngine(context, runtime.proot)
            val token = UUID.randomUUID().toString()
            val path = "/root/$CORE_MODEL_HOME/$CORE_ENGINE_DIR"
            val file = "/root/$CORE_MODEL_HOME/${model.fileName}"
            val command = "cd ${shellQuote(path)} && export LD_LIBRARY_PATH=${shellQuote(path)} && exec ./llama-server" +
                " --host 127.0.0.1 --port 17483 --api-key ${shellQuote(token)} --alias ${shellQuote(model.id)}" +
                " --model ${shellQuote(file)} --ctx-size ${budget.context} --threads ${budget.threads} --n-gpu-layers 0 --parallel 1 --jinja"
            val process = runtime.proot.process(command).start()
            server = Server(modelId, token, process)
            thread(isDaemon = true, name = "craka-llama-output") {
                runCatching { process.inputStream.bufferedReader().useLines { it.forEach { _ -> } } }
            }
            try {
                waitReady(process, token, modelId)
                currentCoroutineContext().ensureActive()
                loaded.value = modelId
                if (project) projectModel = modelId
                token
            } catch (e: Exception) {
                stopNow()
                throw e
            }
        }
    }

    private suspend fun waitReady(process: Process, token: String, modelId: String) {
        repeat(72) {
            currentCoroutineContext().ensureActive()
            check(process.isAlive) { "llama-server exited while loading $modelId." }
            val conn = URI("$CORE_LLAMA_ENDPOINT/models").toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            conn.connectTimeout = 700
            conn.readTimeout = 1000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Authorization", "Bearer $token")
            try {
                if (conn.responseCode in 200..299 && conn.inputStream.use { modelId in it.readBoundedBytes(64_000).decodeToString() }) return
            } catch (_: IOException) {
                Unit
            } finally {
                conn.disconnect()
            }
            delay(550)
        }
        throw IOException("llama-server did not become ready.")
    }

    private fun stopNow() {
        reap?.cancel()
        reap = null
        projectModel = null
        server?.process?.let {
            it.destroy()
            if (!it.waitFor(1500, TimeUnit.MILLISECONDS)) {
                it.destroyForcibly()
                it.waitFor(1, TimeUnit.SECONDS)
            }
        }
        server = null
        loaded.value = null
    }

    suspend fun unload(only: String? = null) = gate.withLock {
        if (only == null || server?.id == only) {
            reap?.cancel()
            withContext(Dispatchers.IO) { stopNow() }
        }
    }

    suspend fun idle() = gate.withLock {
        if (projectModel == null && server != null) {
            reap?.cancel()
            reap = workerScope.launch {
                delay(4 * 60_000L)
                gate.withLock { stopNow() }
            }
        }
    }
}
