package dev.omalauncher.craka

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.AGENTS
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.ui.settings.SettingsPage
import dev.omalauncher.terminal.TerminalCompletion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.io.File

internal const val MAX_AGENT_TASK = 16000
internal data class ModelSettings(val endpoint: String = CORE_LLAMA_ENDPOINT, val model: String = DEFAULT_MODEL_ID) {
    val onPhone get() = endpoint == CORE_LLAMA_ENDPOINT && (
        coreCatalog.any { it.id == model } || model.matches(Regex("gguf-[0-9a-f]{24}"))
    )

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
    val selected = prefs.getString("local_model", null)?.let { raw ->
        runCatching { JSONObject(raw) }.getOrNull()?.let { ModelSettings(it.optString("endpoint"), it.optString("model")) }
    }
    if (selected?.uri() != null) return selected
    val proot = (context.applicationContext as dev.omalauncher.App).runtime.proot
    val legacy = File(proot.home, "$CORE_MODEL_HOME/model-1.ready")
    return ModelSettings(model = if (legacy.isFile) LEGACY_MODEL_ID else DEFAULT_MODEL_ID)
}

internal suspend fun localAutomationPlan(
    runtime: Runtime, context: Context, instruction: String, request: String, schema: JSONObject? = null,
): String = CoreInference.complete(runtime, context, readModelSettings(context),
    listOf(Message("system", instruction), Message("user", request)), schema = schema)

@Composable
internal fun AiScreen(runtime: Runtime, initial: String, reviewTask: Boolean = false) {
    val context = LocalContext.current
    val resources = LocalResources.current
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
    var openingProject by remember { mutableStateOf(false) }
    var adjust by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var generation by remember { mutableStateOf<Job?>(null) }
    var partial by remember { mutableStateOf("") }
    var streamEpoch by remember { mutableIntStateOf(0) }
    var toolsExpanded by rememberSaveable { mutableStateOf(false) }
    var monitor by rememberSaveable { mutableStateOf(false) }
    var modelPanel by rememberSaveable { mutableStateOf(false) }
    fun selectModel(updated: ModelSettings) {
        prefs.edit().putString("local_model", updated.json().toString()).apply()
        settings = updated
        error = null
    }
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
        partial = ""
        val epoch = ++streamEpoch
        generation = scope.launch {
            try {
                val contextWindow = previous.takeLast(12).takeLastWhile { it.text.length < 4500 } + turn
                val references = if (current.onPhone) withContext(Dispatchers.IO) { localCrakaKnowledge(context, input) } else ""
                var attempt = 0
                fun deltas(attemptId: Int): (String) -> Unit = { piece -> scope.launch {
                    if (busy && streamEpoch == epoch && attempt == attemptId) partial = (partial + piece).take(MAX_AGENT_TASK)
                } }
                val agentRequest = localAgentRequest(input)
                val response = if (agentRequest != null) {
                    require(current.onPhone) { "Local agent requires an on-device model." }
                    localSystemAgent(runtime, context, current, agentRequest) { record ->
                        partial = (partial + "\n" + record).take(MAX_AGENT_TASK)
                    }
                } else try {
                    CoreInference.complete(runtime, context, current, systemAwareChat(contextWindow, current.onPhone, references), delta = deltas(attempt))
                } catch (e: ContextLimit) {
                    if (contextWindow.size == 1) throw e
                    partial = ""
                    attempt++
                    CoreInference.complete(runtime, context, current, systemAwareChat(listOf(turn), current.onPhone, references), delta = deltas(attempt))
                }
                updateHistory((previous + turn).takeLast(39) + Message("assistant", response))
            } catch (e: CancellationException) {
                updateHistory(previous)
                prompt = input
                throw e
            } catch (e: Exception) {
                updateHistory(previous)
                prompt = input
                error = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(240))
            } finally {
                streamEpoch++
                busy = false
                partial = ""
                generation = null
            }
        }
    }

    fun launchOpenCode(project: String, draft: String, cloud: Boolean, localRepair: Boolean = false,
        queuedRepair: ProjectQueueItem? = null, mcp: List<CrakaMcpRemote> = emptyList()) {
        fun unavailable() {
            queuedRepair?.let { runtime.completeQueuedRepair(it, TerminalCompletion.Unavailable) }
        }
        if (busy || draft.isBlank() || (mcp.isNotEmpty() && (cloud || localRepair || queuedRepair != null || !settings.onPhone)) || (queuedRepair != null &&
                (cloud || !localRepair || !runtime.canTrackProjectRepair || queuedRepair.project != project))) {
            unavailable()
            return
        }
        if (!runtime.linuxRunning) {
            unavailable()
            runtime.openSettings(SettingsPage.Linux)
            return
        }
        val current = if (localRepair && !settings.onPhone) ModelSettings() else settings
        if (current.uri() == null) {
            unavailable()
            showProject = false
            adjust = true
            return
        }
        error = null
        busy = true
        openingProject = true
        scope.launch(start = if (queuedRepair != null) CoroutineStart.UNDISPATCHED else CoroutineStart.DEFAULT) {
            var handedOff = false
            try {
                val cmd = withContext(Dispatchers.IO) {
                    val workspace = projectDirectory(runtime.proot.home, project)
                    check(runtime.agents.isInstalled(openCode) || runtime.agents.install(openCode))
                    validatePrivateModelEndpoint(requireNotNull(current.uri()))
                    val token = if (current.onPhone) CorePhoneEngine.connect(runtime, context, current.model).also {
                        CorePhoneEngine.idle(project = true)
                    } else null
                    val plan = if (cloud) {
                        val key = checkNotNull(readCloudPlanner(context)) { resources.getString(R.string.craka_auto_cloud_setup) }
                        cloudProjectPlan(key, draft)
                    } else draft
                    localOpenCodeCommand(current, PROJECT_PATH + "/" + workspace.name, systemAwareProjectPrompt(plan,
                        if (current.onPhone) localCrakaKnowledge(context, draft) else ""), token, mcp)
                }
                showProject = false
                if (queuedRepair == null) runtime.terminal(cmd, resources.getString(R.string.craka_opencode), openCode)
                else runtime.trackedTerminal(cmd, resources.getString(R.string.craka_opencode), openCode) { outcome ->
                    runtime.completeQueuedRepair(queuedRepair, outcome)
                }
                handedOff = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(240))
            } finally {
                if (!handedOff) unavailable()
                openingProject = false
                busy = false
            }
        }
    }

    LaunchedEffect(active, history.size) { if (history.isNotEmpty()) scroll.scrollToItem(history.lastIndex) }
    LaunchedEffect(Unit) { if (!reviewTask && initial.isNotBlank()) send() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            Modifier.fillMaxWidth().cliChrome(optical = false).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val status = when {
                !settings.onPhone -> R.string.craka_console_lan
                runtime.linuxRunning -> R.string.craka_console_phone_ready
                else -> R.string.craka_console_phone_stopped
            }
            CrakaText(stringResource(status), Modifier.weight(1f), color = Mint, size = 12)
            CrakaText(settings.model, Modifier.weight(.9f), color = Violet, bold = true, size = 13, maxLines = 2)
            CompanionIndicator(runtime, companionPose(thinking = busy, working = openingProject, failed = error != null))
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
                    error = resources.getString(R.string.craka_console_session_limit)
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
        Box(Modifier.weight(1f).fillMaxWidth().cliChrome(optical = false)) {
            LazyColumn(
                Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(11.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                if (history.isEmpty()) item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        CrakaText(stringResource(R.string.craka_chat_welcome), size = 19, bold = true)
                        CrakaText(stringResource(R.string.craka_console_empty), color = Muted, size = 14)
                        Action(stringResource(R.string.assistant_title)) { context.startActivity(android.content.Intent(context, AssistantActivity::class.java)) }
                    }
                    if (settings.onPhone && !runtime.linuxRunning) {
                        Spacer(Modifier.height(9.dp))
                        Action(stringResource(R.string.craka_linux_setup)) { runtime.openSettings(SettingsPage.Linux) }
                    }
                }
                items(history) { message ->
                    val me = message.role == "user"
                    val accent = if (me) Violet else Mint
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        CrakaText((if (me) "$ " else "> ") + stringResource(if (me) R.string.craka_ai_me else R.string.craka_ai_reply), color = accent, bold = true, size = 12, mono = true)
                        SelectionContainer { CrakaText(message.text, size = 14, mono = true) }
                    }
                }
            }
        }
        error?.let { CrakaText(it, color = Pink, mono = true, size = 12, maxLines = 3) }
        if (busy) {
            CrakaText(partial.ifBlank { stringResource(R.string.craka_wait) }, color = Mint, maxLines = 6)
            if (generation?.isActive == true) Action(stringResource(R.string.assistant_cancel_generation)) { generation?.cancel() }
        }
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Action(stringResource(R.string.craka_agent_terminal), Modifier.weight(1f), enabled = !busy) {
                if (prompt.isNotBlank()) projectTask = prompt.take(MAX_AGENT_TASK)
                showProject = true
            }
            Action("/agent", Modifier.weight(1f), enabled = !busy && settings.onPhone) {
                if (!prompt.startsWith("/agent ")) prompt = "/agent " + prompt
            }
            Action(stringResource(if (toolsExpanded) R.string.craka_chat_hide_tools else R.string.craka_chat_tools), Modifier.weight(1f)) { toolsExpanded = !toolsExpanded }
        }
        if (toolsExpanded) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Action(stringResource(R.string.craka_auto_open), enabled = !busy) {
                if (prompt.isNotBlank()) projectTask = prompt.take(MAX_AGENT_TASK)
                showProject = true
            }
            Action(stringResource(R.string.craka_console_shell), enabled = !busy) { showWorkspace = true }
            Action(stringResource(R.string.craka_chat_settings), enabled = !busy) { adjust = true }
            Action(stringResource(R.string.assistant_models), enabled = !busy) { modelPanel = true }
            Action(stringResource(R.string.assistant_monitor)) { monitor = true }
            Action(stringResource(R.string.craka_chatgpt)) {
                if (prompt.isNotBlank()) {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                        ClipData.newPlainText(resources.getString(R.string.craka_chatgpt), prompt),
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

    if (monitor) InferenceMonitor { monitor = false }

    if (modelPanel) Dialog(onDismissRequest = { modelPanel = false }) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CoreModelPicker(runtime, settings, ::selectModel)
        }
    }

    if (showWorkspace) ShellWorkspace(runtime, prompt) { showWorkspace = false }

    if (showProject) {
        ProjectAgentDialog(
            runtime, projectName, { projectName = it }, projectTask, { projectTask = it },
            busy, error, { showProject = false },
            { project, draft, cloud -> launchOpenCode(project, draft, cloud) },
            { project, repair -> launchOpenCode(project, repair, cloud = false, localRepair = true) },
            { item, repair -> launchOpenCode(item.project, repair, cloud = false, localRepair = true, queuedRepair = item) },
            { project, task, servers -> launchOpenCode(project, task, cloud = false, mcp = servers) },
            settings.onPhone,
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
                    scope.launch { CorePhoneEngine.unload() }
                }
                Action(stringResource(R.string.craka_save), highlight = true) {
                    val updated = ModelSettings(draft.endpoint.trim().trimEnd('/'), draft.model.trim())
                    if (updated.uri() == null) {
                        invalid = true
                    } else {
                        selectModel(updated)
                        adjust = false
                    }
                }
            }
        }
    }
}

internal fun localOpenCodeCommand(settings: ModelSettings, directory: String, prompt: String, token: String?,
    mcp: List<CrakaMcpRemote> = emptyList()): String {
    require(mcp.size <= MAX_CRAKA_MCP && mcp.map { it.name }.distinct().size == mcp.size)
    require(mcp.isEmpty() || settings.onPhone)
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
        ) + mcp.map { JSONObject().put("action", "mcp.use").put("resource", it.name).put("effect", "allow") } + listOf("shell", "webfetch", "websearch", "subagent", "external_directory").map { action ->
            JSONObject().put("action", "tool.use").put("resource", action + ":*").put("effect", "deny")
        }))
        .put("permissions", JSONArray(listOf(
            rule("edit", "ask"), rule("read", "ask"), rule("shell", "deny"),
            rule("webfetch", "deny"), rule("websearch", "deny"), rule("subagent", "deny"),
            rule("external_directory", "deny"),
        ) + mcp.map { rule(it.name + "_*", "ask") } + listOf(rule("opencode_list_mcp_resources", "ask"), rule("opencode_read_mcp_resource", "ask"))))
    if (mcp.isNotEmpty()) config.put("mcp", JSONObject()
        .put("timeout", JSONObject().put("startup", 15_000).put("catalog", 15_000).put("execution", 60_000))
        .put("servers", JSONObject().apply { mcp.forEach { put(it.name, it.config()) } }))
    val argument = if (prompt.isBlank()) "" else " --prompt " + shellQuote(" " + prompt)
    val localEnv = if (token == null) "" else "CRAKA_MODEL_TOKEN=" + shellQuote(token) + " "
    val versionGate = """version=${'$'}(opencode --version) && printf '%s\n' "${'$'}version" | awk '{sub(/\r${'$'}/, ""); sub(/^opencode v/, "")} /^[0-9]+[.][0-9]+[.][0-9]+$/ {split(${'$'}0,v,"[.]"); if (v[1]>2 || (v[1]==2 && (v[2]>2 || (v[2]==2 && v[3]>=3)))) ok=1} END {if (!ok) {print "CRAKA managed sessions require OpenCode 2.2.3+." > "/dev/stderr"; exit 1}}' && """
    return "cd -- " + shellQuote(directory) + " && " + versionGate + "export " + localEnv + "OPENCODE_DISABLE_PROJECT_CONFIG=1 OPENCODE_DISABLE_AUTOUPDATE=1 OPENCODE_CONFIG_CONTENT=" + shellQuote(config.toString()) +
        " && exec opencode --standalone" + argument
}
