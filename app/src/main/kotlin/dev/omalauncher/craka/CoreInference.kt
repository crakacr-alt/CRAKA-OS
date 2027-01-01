package dev.omalauncher.craka

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import dev.omalauncher.Runtime
import dev.omalauncher.R
import dev.omalauncher.linux.shellQuote
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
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

internal enum class CorePause { Thermal, Battery, LowMemory, ModelMemory }

internal fun corePause(device: CoreDevice, bytes: Long? = null): CorePause? = when {
    device.thermal >= PowerManager.THERMAL_STATUS_SEVERE -> CorePause.Thermal
    !device.charging && device.battery in 0..10 -> CorePause.Battery
    device.lowMemory -> CorePause.LowMemory
    bytes != null && device.available < bytes + CORE_GIB * 5 / 4 -> CorePause.ModelMemory
    else -> null
}

internal fun coreInferenceAllowed(device: CoreDevice): Boolean = corePause(device) == null

private fun CorePause.failure(context: Context): CoreLocalFailure = CoreLocalFailure(context, when (this) {
    CorePause.Thermal -> R.string.core_pause_thermal
    CorePause.Battery -> R.string.core_pause_battery
    CorePause.LowMemory -> R.string.core_pause_memory
    CorePause.ModelMemory -> R.string.core_pause_model
})

internal fun coreBudget(device: CoreDevice, bytes: Long, profile: CoreProfile): CoreBudget? {
    if (corePause(device, bytes) != null) return null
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
        schema: JSONObject? = null,
        releaseAfter: Boolean = false,
    ): String {
        queue.update { it + 1 }
        try {
            return lock.withLock {
                val endpoint = requireNotNull(settings.uri())
                withContext(Dispatchers.IO) { validatePrivateModelEndpoint(endpoint) }
                var completed = false
                try {
                    val secret = if (settings.onPhone) CorePhoneEngine.connect(runtime, context, settings.model) else null
                    val response = completeOnEndpoint(settings, messages, secret, maxTokens, delta, schema)
                    completed = true
                    response
                } finally {
                    if (settings.onPhone) withContext(NonCancellable) {
                        if (releaseAfter) {
                            if (!CorePhoneEngine.releaseProbe(settings.model) && completed)
                                throw CoreLocalFailure(context, R.string.core_start_stop)
                        } else CorePhoneEngine.idle()
                    }
                }
            }
        } finally {
            queue.update { it - 1 }
        }
    }

    private suspend fun completeOnEndpoint(
        settings: ModelSettings, messages: List<Message>, token: String?, maxTokens: Int, delta: ((String) -> Unit)?, schema: JSONObject?,
    ): String = exchange(URI(settings.endpoint + "/chat/completions")) { connection, job ->
        val start = SystemClock.elapsedRealtime()
        var first: Long? = null
        val body = JSONObject().put("model", settings.model)
            .put("stream", delta != null).put("max_tokens", maxTokens.coerceIn(1, 2600))
            .put("messages", JSONArray(messages.map(Message::json)))
        if (settings.onPhone && schema != null) {
            body.put("response_format", JSONObject().put("type", "json_schema").put("schema", schema))
        }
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

internal enum class CoreStartupProblem {
    Unknown, TimedOut, Memory, Port, Engine, Model
}

internal fun coreStartupProblem(line: String): CoreStartupProblem? {
    val lower = line.lowercase(java.util.Locale.ROOT)
    return when {
        listOf("out of memory", "cannot allocate memory", "failed to allocate", "allocation failed", "bad_alloc", "not enough memory").any { it in lower } -> CoreStartupProblem.Memory
        listOf("address already in use", "failed to bind", "couldn't bind", "could not bind").any { it in lower } -> CoreStartupProblem.Port
        listOf("error while loading shared libraries", "cannot open shared object file", "exec format error", "illegal instruction").any { it in lower } ||
            ("glibc_" in lower && "not found" in lower) -> CoreStartupProblem.Engine
        listOf("unknown model architecture", "unsupported model architecture", "unknown model type", "invalid magic", "wrong number of tensors", "invalid gguf", "model not supported").any { it in lower } -> CoreStartupProblem.Model
        else -> null
    }
}

internal fun coreStartupRetry(problem: CoreStartupProblem): Boolean =
    problem != CoreStartupProblem.Engine && problem != CoreStartupProblem.Model

internal fun coreRetryBudget(budget: CoreBudget): CoreBudget =
    CoreBudget(minOf(2, budget.threads), minOf(2048, budget.context))

internal const val CORE_STARTUP_ATTEMPT_MS = 75_000L
internal const val CORE_LOCAL_REPLY_MS = 270_000L
internal fun coreAssistantDeadline(wantsCloud: Boolean): Long = if (wantsCloud) 420_000L else CORE_LOCAL_REPLY_MS

internal fun coreReadyModel(payload: String, modelId: String): Boolean = runCatching {
    val data = JSONObject(payload).getJSONArray("data")
    (0 until minOf(data.length(), 100)).any { data.optJSONObject(it)?.optString("id") == modelId }
}.getOrDefault(false)

private fun corePortAvailable(): Boolean = runCatching {
    ServerSocket().use {
        it.reuseAddress = true
        it.bind(InetSocketAddress("127.0.0.1", 17483))
    }
    true
}.getOrDefault(false)

internal open class CoreLocalFailure(context: Context, label: Int, exitCode: Int? = null) : IOException(
    context.getString(label) + (exitCode?.let { " [exit=$it]" } ?: ""),
)

private class CoreStartupFailure(val problem: CoreStartupProblem, context: Context, exitCode: Int? = null) : CoreLocalFailure(
    context, when (problem) {
        CoreStartupProblem.Unknown -> R.string.core_start_unknown
        CoreStartupProblem.TimedOut -> R.string.core_start_timeout
        CoreStartupProblem.Memory -> R.string.core_start_memory
        CoreStartupProblem.Port -> R.string.core_start_port
        CoreStartupProblem.Engine -> R.string.core_start_engine
        CoreStartupProblem.Model -> R.string.core_start_model
    }, exitCode,
)

internal object CorePhoneEngine {
    val loaded = MutableStateFlow<String?>(null)
    private data class Server(val id: String, val token: String, val process: Process)
    private val gate = Mutex()
    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: Server? = null
    private var reap: Job? = null
    private var projectLease: Server? = null

    suspend fun connect(runtime: Runtime, context: Context, modelId: String, project: Boolean = false): String = gate.withLock {
        withContext(Dispatchers.IO) {
            check(runtime.linuxRunning) { "Start Arch Linux before using an on-device model." }
            val model = CoreModels.all(context).singleOrNull { it.id == modelId }
                ?: throw IOException("On-device model is unavailable.")
            check(model.installed(runtime.proot)) { "Install ${model.name} in AI Models." }
            server?.takeIf { it.id == modelId && it.process.isAlive && loaded.value == modelId }?.let {
                corePause(coreDevice(context))?.let { pause ->
                    if (projectLease !== it) stopNow()
                    throw pause.failure(context)
                }
                currentCoroutineContext().ensureActive()
                if (project) scheduleIdle(it, project = true)
                else if (projectLease !== it) reap?.cancel()
                return@withContext it.token
            }
            if (projectLease?.process?.isAlive == true)
                throw CoreLocalFailure(context, R.string.core_project_busy)
            if (!stopNow()) throw CoreLocalFailure(context, R.string.core_start_stop)
            suspend fun safeBudget(): CoreBudget {
                for (i in 0 until 8) {
                    val device = coreDevice(context)
                    coreBudget(device, model.bytes, coreProfile(context))?.let { return it }
                    val pause = corePause(device, model.bytes)
                    if (pause != CorePause.LowMemory && pause != CorePause.ModelMemory) break
                    delay(150)
                }
                val device = coreDevice(context)
                return coreBudget(device, model.bytes, coreProfile(context))
                    ?: throw requireNotNull(corePause(device, model.bytes)).failure(context)
            }
            val budget = safeBudget()
            if (!File(modelDir(runtime.proot), "$CORE_ENGINE_DIR/llama-server").canExecute())
                throw CoreLocalFailure(context, R.string.core_start_engine)
            val path = "/root/$CORE_MODEL_HOME/$CORE_ENGINE_DIR"
            val file = "/root/$CORE_MODEL_HOME/${model.fileName}"
            suspend fun attempt(attemptBudget: CoreBudget): String {
                if (!corePortAvailable()) throw CoreStartupFailure(CoreStartupProblem.Port, context)
                val token = UUID.randomUUID().toString()
                val command = "cd ${shellQuote(path)} && export LD_LIBRARY_PATH=${shellQuote(path)} && exec ./llama-server" +
                    " --host 127.0.0.1 --port 17483 --api-key ${shellQuote(token)} --alias ${shellQuote(model.id)}" +
                    " --model ${shellQuote(file)} --ctx-size ${attemptBudget.context} --threads ${attemptBudget.threads} --n-gpu-layers 0 --parallel 1 --jinja"
                val process = runtime.proot.process(command).start()
                server = Server(modelId, token, process)
                val problem = AtomicReference(CoreStartupProblem.Unknown)
                val reader = thread(isDaemon = true, name = "craka-llama-output") {
                    runCatching {
                        process.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                coreStartupProblem(line.take(2048))?.let { detected ->
                                    problem.compareAndSet(CoreStartupProblem.Unknown, detected)
                                }
                            }
                        }
                    }
                }
                try {
                    waitReady(process, token, modelId, context, problem, reader)
                    currentCoroutineContext().ensureActive()
                    loaded.value = modelId
                    if (project) server?.let { scheduleIdle(it, project = true) }
                    return token
                } catch (e: Exception) {
                    stopNow()
                    throw e
                }
            }
            try {
                attempt(budget)
            } catch (e: CoreStartupFailure) {
                if (!coreStartupRetry(e.problem)) throw e
                delay(500)
                if (!stopNow()) throw CoreLocalFailure(context, R.string.core_start_stop)
                attempt(coreRetryBudget(safeBudget()))
            }
        }
    }

    private suspend fun waitReady(
        process: Process, token: String, modelId: String, context: Context,
        problem: AtomicReference<CoreStartupProblem>, reader: Thread,
    ) {
        val deadline = SystemClock.elapsedRealtime() + CORE_STARTUP_ATTEMPT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            currentCoroutineContext().ensureActive()
            if (!process.isAlive) {
                reader.join(300)
                val exit = process.exitValue()
                throw CoreStartupFailure(problem.get(), context, exit)
            }
            corePause(coreDevice(context))?.let { throw it.failure(context) }
            val conn = URI("$CORE_LLAMA_ENDPOINT/models").toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            conn.connectTimeout = 700
            conn.readTimeout = 1000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Authorization", "Bearer $token")
            try {
                if (conn.responseCode in 200..299 && conn.inputStream.use {
                        coreReadyModel(it.readBoundedBytes(64_000).decodeToString(), modelId)
                    } && process.isAlive) return
            } catch (_: IOException) {
                Unit
            } finally {
                conn.disconnect()
            }
            delay(550)
        }
        throw CoreStartupFailure(problem.get().takeUnless { it == CoreStartupProblem.Unknown } ?: CoreStartupProblem.TimedOut, context)
    }

    private fun stopNow(): Boolean {
        reap?.cancel()
        reap = null
        projectLease = null
        loaded.value = null
        val process = server?.process
        if (process != null && process.isAlive) {
            process.destroy()
            if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                process.waitFor(1, TimeUnit.SECONDS)
            }
            if (process.isAlive) return false
        }
        server = null
        return true
    }

    suspend fun unload(only: String? = null) = gate.withLock {
        if (only == null || server?.id == only) {
            withContext(Dispatchers.IO) { stopNow() }
        }
        Unit
    }

    suspend fun releaseProbe(modelId: String): Boolean = gate.withLock {
        val current = server
        if (current != null && current.id == modelId && projectLease !== current)
            withContext(Dispatchers.IO) { stopNow() }
        else true
    }

    suspend fun idle(project: Boolean = false) = gate.withLock {
        val current = server ?: return@withLock
        if (!project && projectLease === current) return@withLock
        scheduleIdle(current, project)
    }

    private fun scheduleIdle(current: Server, project: Boolean) {
        if (project) projectLease = current
        reap?.cancel()
        reap = workerScope.launch {
            delay(if (project) 30 * 60_000L else 4 * 60_000L)
            gate.withLock {
                if (server === current) stopNow()
            }
        }
    }
}
