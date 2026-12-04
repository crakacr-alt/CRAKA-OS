package dev.omalauncher.craka

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.AGENTS
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.URI
import java.util.UUID
import kotlin.concurrent.thread

internal const val MAX_AGENT_TASK = 16000
private const val PHONE_ENDPOINT = "http://127.0.0.1:17483/v1"
private const val PHONE_MODEL = "qwen2.5-coder-1.5b"
private const val MODEL_DIRECTORY = ".local/share/craka-ai"
private const val GUEST_MODEL_DIRECTORY = "/root/.local/share/craka-ai"
private const val MODEL_MARK = "model-1.ready"

internal data class ModelSettings(val endpoint: String = PHONE_ENDPOINT, val model: String = PHONE_MODEL) {
    val onPhone get() = endpoint == PHONE_ENDPOINT && model == PHONE_MODEL

    fun uri(): URI? {
        val uri = runCatching { URI(endpoint) }.getOrNull() ?: return null
        return uri.takeIf {
            it.scheme in listOf("http", "https") && it.host != null && it.userInfo == null &&
                it.query == null && it.fragment == null && it.path == "/v1" &&
                model.isNotBlank() && model.length <= 180 && model.none(Char::isISOControl)
        }
    }

    fun json() = JSONObject().put("endpoint", endpoint).put("model", model)
}

internal data class Message(val role: String, val text: String) {
    fun json(): JSONObject = JSONObject().put("role", role).put("content", text)
}

private fun localAddress(address: InetAddress): Boolean {
    val bytes = address.address
    return address.isSiteLocalAddress || address.isLoopbackAddress ||
        (bytes.size == 4 && (bytes[0].toInt() and 255) == 100 && (bytes[1].toInt() and 192) == 64) ||
        (bytes.size == 16 && (bytes[0].toInt() and 254) == 252)
}

private fun requireLocal(endpoint: URI) {
    val addresses = InetAddress.getAllByName(endpoint.host.removePrefix("[").removeSuffix("]"))
    require(addresses.isNotEmpty() && addresses.all(::localAddress)) { "Use a local or private model endpoint." }
}

private object PhoneModel {
    private var worker: Process? = null
    private var token: String? = null

    @Synchronized
    fun start(proot: Proot): String {
        if (worker?.isAlive == true) return checkNotNull(token)
        check(File(File(proot.home, MODEL_DIRECTORY), MODEL_MARK).isFile) { "Install the local model in Linux setup." }
        val fresh = UUID.randomUUID().toString()
        val path = "$GUEST_MODEL_DIRECTORY/llama-b12969"
        val command = "cd $path && export LD_LIBRARY_PATH=$path && exec ./llama-server" +
            " --host 127.0.0.1 --port 17483 --api-key $fresh --alias $PHONE_MODEL" +
            " --model $GUEST_MODEL_DIRECTORY/model.gguf --ctx-size 8192 --n-gpu-layers 0 --threads 4 --jinja"
        val process = proot.process(command).start()
        worker = process
        token = fresh
        thread(isDaemon = true, name = "craka-llama-output") {
            runCatching { process.inputStream.bufferedReader().useLines { lines -> lines.forEach { _ -> } } }
        }
        return fresh
    }

    @Synchronized
    fun stop() {
        worker?.destroy()
        worker = null
        token = null
    }

    fun waitReady(secret: String) {
        repeat(40) {
            synchronized(this) { if (worker?.isAlive != true) throw IOException("llama-server stopped during startup.") }
            val connection = URI("http://127.0.0.1:17483/v1/models").toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 700
                connection.readTimeout = 1200
                connection.setRequestProperty("Authorization", "Bearer $secret")
                if (connection.responseCode in 200..299) {
                    if (connection.inputStream.bufferedReader().use { PHONE_MODEL in it.readText() }) return
                }
            } catch (_: IOException) {
                Unit
            } finally {
                connection.disconnect()
            }
            Thread.sleep(500)
        }
        throw IOException("llama-server is still loading. Retry after a moment.")
    }
}

private class ContextLimit : IOException()

private fun complete(settings: ModelSettings, messages: List<Message>, token: String?): String {
    val endpoint = requireNotNull(settings.uri())
    requireLocal(endpoint)
    val payload = JSONObject().put("model", settings.model).put("stream", false)
        .put("max_tokens", 1536).put("messages", JSONArray(messages.map(Message::json)))
    val connection = URI(settings.endpoint + "/chat/completions").toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        connection.connectTimeout = 8000
        connection.readTimeout = 150000
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("Connection", "close")
        token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
        val request = payload.toString().encodeToByteArray()
        connection.setFixedLengthStreamingMode(request.size)
        connection.outputStream.use { it.write(request) }
        val status = connection.responseCode
        if (status !in 200..299) {
            val response = connection.errorStream?.use { it.readBoundedBytes(12000) }?.decodeToString().orEmpty()
            if (status in listOf(400, 413, 422) && (
                response.contains("context", ignoreCase = true) ||
                    response.contains("too many tokens", ignoreCase = true)
                )
            ) throw ContextLimit()
            throw IOException("HTTP $status")
        }
        val data = connection.inputStream.use { it.readBoundedBytes(1024 * 1024) }
        return JSONObject(data.decodeToString()).getJSONArray("choices")
            .getJSONObject(0).getJSONObject("message").getString("content").trim()
    } finally {
        connection.disconnect()
    }
}

internal fun java.io.InputStream.readBoundedBytes(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream(minOf(limit, 16384))
    val buffer = ByteArray(minOf(limit, 16384).coerceAtLeast(1))
    while (output.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - output.size()))
        if (count < 0) break
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

internal fun readModelSettings(context: Context): ModelSettings {
    val prefs = context.getSharedPreferences("craka-personal", Context.MODE_PRIVATE)
    val raw = prefs.getString("local_model", null) ?: return ModelSettings()
    val stored = runCatching { JSONObject(raw) }.getOrNull() ?: return ModelSettings()
    return ModelSettings(stored.optString("endpoint"), stored.optString("model"))
}

private fun modelConnection(runtime: Runtime, settings: ModelSettings): String? {
    requireLocal(requireNotNull(settings.uri()))
    if (!settings.onPhone) return null
    check(runtime.linuxRunning) { "Start Linux to use the model on the phone." }
    return PhoneModel.start(runtime.proot).also { PhoneModel.waitReady(it) }
}

internal suspend fun localAutomationPlan(runtime: Runtime, context: Context, instruction: String, request: String): String =
    withContext(Dispatchers.IO) {
        val settings = readModelSettings(context)
        val token = modelConnection(runtime, settings)
        complete(settings, listOf(Message("system", instruction), Message("user", request)), token)
    }

@Composable
internal fun AiScreen(runtime: Runtime, initial: String, reviewTask: Boolean = false) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("craka-personal", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(readModelSettings(context)) }
    var prompt by rememberSaveable { mutableStateOf(if (reviewTask) "" else initial) }
    var showProject by rememberSaveable { mutableStateOf(reviewTask) }
    var projectTask by rememberSaveable { mutableStateOf(if (reviewTask) initial else "") }
    var projectName by rememberSaveable { mutableStateOf("") }
    val console = remember { ConsoleSessions(context) }
    var sessions by remember { mutableStateOf(console.read()) }
    var active by rememberSaveable { mutableIntStateOf(console.active().takeIf { id -> sessions.any { it.id == id } } ?: sessions.first().id) }
    var showWorkspace by rememberSaveable { mutableStateOf(false) }
    var voiceStatus by remember { mutableStateOf<String?>(null) }
    var voiceFailed by remember { mutableStateOf(false) }
    val history = sessions.firstOrNull { it.id == active }?.messages.orEmpty()
    fun updateHistory(messages: List<Message>, persist: Boolean = true) {
        sessions = sessions.map { if (it.id == active) it.copy(messages = messages) else it }
        if (persist) console.save(sessions, active)
    }
    var busy by remember { mutableStateOf(false) }
    var adjust by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scroll = rememberLazyListState()
    val openCode = AGENTS.first { it.bin == "opencode" }

    fun send() {
        val input = prompt.trim()
        if (input.isEmpty() || busy) return
        val current = settings
        if (current.uri() == null) {
            adjust = true
            return
        }
        val turn = Message("user", input)
        val previous = history
        updateHistory(previous + turn, persist = false)
        prompt = ""
        busy = true
        error = null
        scope.launch {
            try {
                val (response, reset) = withContext(Dispatchers.IO) {
                    val token = modelConnection(runtime, current)
                    val contextWindow = previous.takeLast(12).takeLastWhile { it.text.length < 4500 } + turn
                    try {
                        complete(current, contextWindow, token) to false
                    } catch (e: ContextLimit) {
                        if (contextWindow.size == 1) throw e
                        complete(current, listOf(turn), token) to true
                    }
                }
                updateHistory((if (reset) listOf(turn) else (previous + turn).takeLast(39)) + Message("assistant", response))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateHistory(previous)
                prompt = input
                error = context.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(240))
            } finally {
                busy = false
            }
        }
    }

    fun launchOpenCode(project: String, draft: String, cloud: Boolean) {
        if (busy || draft.isBlank()) return
        if (!runtime.linuxRunning) {
            runtime.openSettings(SettingsPage.Linux)
            return
        }
        val current = settings
        if (current.uri() == null) {
            showProject = false
            adjust = true
            return
        }
        error = null
        busy = true
        scope.launch {
            try {
                val cmd = withContext(Dispatchers.IO) {
                    val workspace = projectDirectory(runtime.proot.home, project)
                    check(runtime.agents.isInstalled(openCode) || runtime.agents.install(openCode))
                    val token = modelConnection(runtime, current)
                    val plan = if (cloud) {
                        val key = checkNotNull(readCloudPlanner(context)) { context.getString(R.string.craka_auto_cloud_setup) }
                        cloudProjectPlan(key, draft)
                    } else draft
                    localOpenCodeCommand(current, PROJECT_PATH + "/" + workspace.name, plan, token)
                }
                showProject = false
                runtime.terminal(cmd, context.getString(R.string.craka_opencode), openCode)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = context.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(240))
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(active, history.size) { if (history.isNotEmpty()) scroll.scrollToItem(history.lastIndex) }
    LaunchedEffect(Unit) { if (!reviewTask && initial.isNotBlank()) send() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            Modifier.fillMaxWidth().background(ConsoleSurface).padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val status = when {
                !settings.onPhone -> R.string.craka_console_lan
                runtime.linuxRunning -> R.string.craka_console_phone_ready
                else -> R.string.craka_console_phone_stopped
            }
            CrakaText(stringResource(status), Modifier.weight(1f), color = Mint, mono = true, size = 11)
            CrakaText(settings.model, Modifier.weight(.9f), color = Violet, mono = true, size = 11, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((index, session) in sessions.withIndex()) key(session.id) {
                Action(
                    session.title ?: stringResource(R.string.craka_console_session, index + 1),
                    highlight = active == session.id, enabled = !busy,
                ) {
                    if (active != session.id) {
                        active = session.id
                        prompt = ""
                        error = null
                        console.save(sessions, active)
                    }
                }
            }
            Action(stringResource(R.string.craka_new_chat), enabled = !busy) {
                if (sessions.size >= CONSOLE_SESSION_LIMIT) {
                    error = context.getString(R.string.craka_console_session_limit)
                } else {
                    active = (sessions.maxOfOrNull { it.id } ?: 0) + 1
                    sessions = sessions + ConsoleSession(active)
                    prompt = ""
                    error = null
                    console.save(sessions, active)
                }
            }
            if (sessions.size > 1) Action(stringResource(R.string.craka_console_close_session), enabled = !busy) {
                sessions = sessions.filterNot { it.id == active }
                active = sessions.last().id
                prompt = ""
                error = null
                console.save(sessions, active)
            }
        }
        ConsoleGrid(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (history.isEmpty()) item {
                    CrakaText(stringResource(R.string.craka_console_empty), color = Muted, mono = true)
                    if (settings.onPhone && !runtime.linuxRunning) {
                        Spacer(Modifier.height(9.dp))
                        Action(stringResource(R.string.craka_linux_setup)) { runtime.openSettings(SettingsPage.Linux) }
                    }
                }
                items(history) { message ->
                    val me = message.role == "user"
                    val accent = if (me) Violet else Mint
                    Row(Modifier.fillMaxWidth().background(ConsoleSurface)) {
                        Spacer(Modifier.width(3.dp).height(32.dp).background(accent))
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            CrakaText(stringResource(if (me) R.string.craka_ai_me else R.string.craka_ai_reply), color = accent, bold = true, mono = true, size = 12)
                            SelectionContainer { CrakaText(message.text, mono = true) }
                        }
                    }
                }
            }
        }
        error?.let { CrakaText(it, color = Pink, mono = true, size = 12, maxLines = 3) }
        if (busy) CrakaText(stringResource(R.string.craka_wait), color = Mint, mono = true)
        voiceStatus?.let { CrakaText(it, color = if (voiceFailed) Pink else Mint, mono = true, size = 11, maxLines = 2) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ConsoleInput(prompt, { prompt = it }, stringResource(R.string.craka_console_prompt), Modifier.weight(1f), ::send)
            ConsoleVoice(enabled = !busy, onStatus = { text, failed ->
                voiceStatus = text
                voiceFailed = failed
            }) { heard ->
                prompt = listOf(prompt, heard).filter(String::isNotBlank).joinToString(" ").take(MAX_AGENT_TASK)
            }
            Action(stringResource(R.string.craka_send), highlight = true, enabled = !busy && prompt.isNotBlank(), onClick = ::send)
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Action(stringResource(R.string.craka_auto_open), enabled = !busy) {
                if (prompt.isNotBlank()) projectTask = prompt.take(MAX_AGENT_TASK)
                showProject = true
            }
            Action(stringResource(R.string.craka_console_shell), enabled = !busy) { showWorkspace = true }
            Action(stringResource(R.string.craka_chat_settings), enabled = !busy) { adjust = true }
            Action(stringResource(R.string.craka_chatgpt)) {
                if (prompt.isNotBlank()) {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                        ClipData.newPlainText(context.getString(R.string.craka_chatgpt), prompt),
                    )
                }
                context.openWeb("https://chatgpt.com/")
            }
            Action(stringResource(R.string.craka_import_reply), enabled = !busy) {
                val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                if (clip != null && clip.itemCount > 0) {
                    prompt = clip.getItemAt(0).text?.toString()?.take(MAX_AGENT_TASK).orEmpty().ifBlank { prompt }
                }
            }
            Action(stringResource(R.string.craka_codex)) { context.openWeb("https://chatgpt.com/codex") }
        }
    }

    if (showWorkspace) ShellWorkspace(runtime, prompt) { showWorkspace = false }

    if (showProject) {
        ProjectAgentDialog(
            runtime, projectName, { projectName = it }, projectTask, { projectTask = it },
            busy, error, { showProject = false }, ::launchOpenCode,
        )
    }

    if (adjust) {
        var draft by remember { mutableStateOf(settings) }
        var invalid by remember { mutableStateOf(false) }
        Dialog(onDismissRequest = { adjust = false }) {
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(stringResource(R.string.craka_chat_settings), bold = true, size = 17)
                LabeledField(R.string.craka_endpoint, draft.endpoint) { draft = draft.copy(endpoint = it) }
                LabeledField(R.string.craka_model, draft.model) { draft = draft.copy(model = it) }
                if (invalid) CrakaText(stringResource(R.string.craka_model_invalid), color = Pink)
                Action(stringResource(R.string.craka_ai_phone)) { draft = ModelSettings() }
                Action(stringResource(R.string.craka_ai_stop), enabled = !busy) {
                    scope.launch(Dispatchers.IO) { PhoneModel.stop() }
                }
                Action(stringResource(R.string.craka_save), highlight = true) {
                    val updated = ModelSettings(draft.endpoint.trim().trimEnd('/'), draft.model.trim())
                    if (updated.uri() == null) {
                        invalid = true
                    } else {
                        prefs.edit().putString("local_model", updated.json().toString()).apply()
                        settings = updated
                        error = null
                        adjust = false
                    }
                }
            }
        }
    }
}

internal fun localOpenCodeCommand(settings: ModelSettings, directory: String, prompt: String, token: String?): String {
    val modelId = settings.model
    val rule = { action: String, effect: String ->
        JSONObject().put("action", action).put("resource", "*").put("effect", effect)
    }
    val provider = JSONObject().put("name", "CRAKA Local").apply {
        if (token != null) put("env", JSONArray().put("CRAKA_MODEL_TOKEN"))
    }
        .put("package", "@opencode/ai/providers/openai-compatible")
        .put("settings", JSONObject().put("baseURL", settings.endpoint).apply { token?.let { put("apiKey", "{env:CRAKA_MODEL_TOKEN}") } })
        .put("models", JSONObject().put(modelId, JSONObject().put("name", modelId)))
    val config = JSONObject()
        .put("model", "craka/" + modelId)
        .put("providers", JSONObject().put("craka", provider))
        .put("policies", JSONArray(listOf(
            rule("provider.use", "deny"),
            JSONObject().put("action", "provider.use").put("resource", "craka").put("effect", "allow"),
            rule("mcp.use", "deny"), rule("skill.use", "deny"), rule("plugin.use", "deny"),
        ) + listOf("shell", "webfetch", "websearch", "subagent", "external_directory").map { action ->
            JSONObject().put("action", "tool.use").put("resource", action + ":*").put("effect", "deny")
        }))
        .put("permissions", JSONArray(listOf(
            rule("edit", "ask"), rule("read", "ask"), rule("shell", "deny"),
            rule("webfetch", "deny"), rule("websearch", "deny"), rule("subagent", "deny"),
            rule("external_directory", "deny"),
        )))
    val argument = if (prompt.isBlank()) "" else " --prompt " + shellQuote(" " + prompt)
    val localEnv = if (token == null) "" else "CRAKA_MODEL_TOKEN=" + shellQuote(token) + " "
    return "cd -- " + shellQuote(directory) + " && export " + localEnv + "OPENCODE_DISABLE_PROJECT_CONFIG=1 OPENCODE_DISABLE_AUTOUPDATE=1 OPENCODE_CONFIG_CONTENT=" + shellQuote(config.toString()) +
        " && exec opencode --standalone" + argument
}
