package dev.omalauncher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.saveable.rememberSaveable
import android.text.format.Formatter
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.craka.SenkoDesktopWidget
import dev.omalauncher.craka.senkoWidgetEnabled
import dev.omalauncher.craka.CrakaActivity
import dev.omalauncher.craka.CrakaText
import dev.omalauncher.craka.AssistantActivity
import dev.omalauncher.craka.CoreDevice
import dev.omalauncher.craka.CorePhoneEngine
import dev.omalauncher.craka.coreDevice
import dev.omalauncher.craka.senkoMode
import dev.omalauncher.craka.senkoPrefs
import kotlinx.coroutines.delay
import dev.omalauncher.craka.PROJECT_PATH
import dev.omalauncher.craka.projectDirectories
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CliBackground = Color(0xF5081014)
private val CliGreen = Color(0xFF91F1B5)
private val CliInk = Color(0xFFE5EEE9)
private val CliMuted = Color(0xFF9AACA5)
private val CliLine = Color(0xFF294039)

internal enum class WorkspaceCommand(val token: String, val label: Int) {
    Help("help", R.string.craka_cli_help),
    Status("status", R.string.craka_cli_status),
    Terminal("terminal", R.string.craka_terminal_short),
    Start("start", R.string.home_start_linux),
    Setup("setup", R.string.craka_linux_setup),
    Files("files", R.string.craka_files),
    Apps("apps", R.string.craka_apps_short),
    Ssh("ssh", R.string.craka_servers),
    Monitor("monitor", R.string.craka_monitor_title),
    Diagnostics("diagnostics", R.string.craka_system_title),
    OpenCode("opencode", R.string.craka_cli_opencode),
    Sftp("sftp", R.string.craka_sftp),
    Network("network", R.string.craka_network),
    Infra("infra", R.string.craka_desk_docker),
    Ai("ai", R.string.craka_desk_open_console),
    Git("git", R.string.craka_git),
    Agent("agent", R.string.craka_auto_open),
    Senko("senko", R.string.assistant_title),
    Projects("projects", R.string.craka_desk_projects),
    Clear("clear", R.string.craka_cli_clear),
    History("history", R.string.craka_cli_history),
}

internal fun parseWorkspaceCommand(input: String): WorkspaceCommand? {
    val token = input.trim().lowercase(java.util.Locale.ROOT)
    return WorkspaceCommand.entries.firstOrNull { it.token == token } ?: when (token) {
        "system" -> WorkspaceCommand.Status
        else -> null
    }
}

internal fun workspaceCompletions(input: String): List<String> {
    val prefix = input.trim().lowercase(java.util.Locale.ROOT)
    if (prefix.isEmpty() || prefix.any(Char::isWhitespace)) return emptyList()
    return (WorkspaceCommand.entries.map { it.token } + listOf("system"))
        .filter { it.startsWith(prefix) }.sorted()
}

internal fun workspaceHistory(previous: List<String>, command: WorkspaceCommand): List<String> =
    (previous.filterNot { it == command.token } + command.token).takeLast(30)

private data class CliReading(val device: CoreDevice, val batteryTemperature: Float?)

private fun cliReading(context: android.content.Context): CliReading {
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val raw = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
    return CliReading(coreDevice(context), raw.takeIf { it in -400..1000 }?.div(10f))
}

@Composable
internal fun LinuxWorkspace(runtime: Runtime, state: LauncherState, modifier: Modifier, scrollState: ScrollState) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val phase = linuxPhase(runtime)
    val running = runtime.linuxRunning
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val projects by produceState(emptyList<String>(), running, resumed) {
        value = emptyList()
        if (running && resumed) value = withContext(Dispatchers.IO) {
            runCatching { projectDirectories(runtime.proot.home).take(4).map { it.name } }.getOrDefault(emptyList())
        }
    }
    var input by remember { mutableStateOf(TextFieldValue("")) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    var history by remember { mutableStateOf(emptyList<String>()) }
    var historyIndex by remember { mutableIntStateOf(-1) }
    var draft by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }
    var showCommands by rememberSaveable { mutableStateOf(true) }
    var lastCommand by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val reading by produceState<CliReading?>(null, resumed) {
        while (resumed) {
            value = withContext(Dispatchers.IO) { runCatching { cliReading(context) }.getOrNull() }
            delay(10_000)
        }
    }
    val loaded by CorePhoneEngine.loaded.collectAsState()
    fun setInput(value: String) { input = TextFieldValue(value, TextRange(value.length)) }
    fun complete() {
        val matches = workspaceCompletions(input.text)
        if (matches.size == 1) setInput(matches.single())
        else if (matches.size > 1) {
            val common = matches.reduce { a, b -> a.commonPrefixWith(b) }
            if (common.length > input.text.trim().length) setInput(common)
        }
    }
    fun recall(older: Boolean) {
        if (history.isEmpty()) return
        if (older) {
            if (historyIndex == -1) { draft = input.text; historyIndex = history.lastIndex }
            else historyIndex = (historyIndex - 1).coerceAtLeast(0)
            setInput(history[historyIndex])
        } else if (historyIndex != -1) {
            if (historyIndex == history.lastIndex) { historyIndex = -1; setInput(draft) }
            else { historyIndex++; setInput(history[historyIndex]) }
        }
    }
    val status = when {
        running -> R.string.craka_desk_running
        phase == LinuxPhase.Stopped -> R.string.craka_desk_stopped
        phase == LinuxPhase.Installing || phase == LinuxPhase.Checking -> R.string.craka_wait
        else -> R.string.craka_desk_setup
    }
    fun tool(route: String) = CrakaActivity.open(context, route)
    fun execute(command: WorkspaceCommand) {
        feedback = null
        showHistory = false
        lastCommand = command.token
        if (command != WorkspaceCommand.Clear && command != WorkspaceCommand.History) history = workspaceHistory(history, command)
        historyIndex = -1
        when (command) {
            WorkspaceCommand.Help -> { showCommands = true; feedback = R.string.craka_cli_help_text }
            WorkspaceCommand.Status -> feedback = status
            WorkspaceCommand.Terminal -> if (running) runtime.terminal(null, resources.getString(R.string.craka_terminal))
                else feedback = R.string.craka_cli_start_first
            WorkspaceCommand.Start -> when {
                running -> feedback = R.string.craka_desk_running
                phase == LinuxPhase.Stopped -> runtime.startLinux()
                else -> state.show(SettingsPage.Linux)
            }
            WorkspaceCommand.Setup -> state.show(SettingsPage.Linux)
            WorkspaceCommand.Files -> runtime.openFiles()
            WorkspaceCommand.Apps -> state.open()
            WorkspaceCommand.Ssh -> tool(CrakaActivity.SERVERS)
            WorkspaceCommand.Monitor -> tool(CrakaActivity.MONITOR)
            WorkspaceCommand.Diagnostics -> tool(CrakaActivity.SYSTEM)
            WorkspaceCommand.OpenCode -> if (running) runtime.terminal("exec opencode", "OpenCode") else feedback = R.string.craka_cli_start_first
            WorkspaceCommand.Sftp -> tool(CrakaActivity.FILES)
            WorkspaceCommand.Network -> tool(CrakaActivity.NETWORK)
            WorkspaceCommand.Infra -> tool(CrakaActivity.INFRA)
            WorkspaceCommand.Ai -> tool(CrakaActivity.AI)
            WorkspaceCommand.Git -> tool(CrakaActivity.GIT)
            WorkspaceCommand.Agent -> CrakaActivity.open(context, CrakaActivity.AI, reviewTask = true)
            WorkspaceCommand.Senko -> context.startActivity(Intent(context, AssistantActivity::class.java).putExtra(AssistantActivity.COMPACT, true))
            WorkspaceCommand.Projects -> { showCommands = true; feedback = R.string.craka_desk_projects_hint }
            WorkspaceCommand.Clear -> { lastCommand = null; showCommands = false; showHistory = false }
            WorkspaceCommand.History -> showHistory = true
        }
    }
    fun submit() {
        if (input.text.isBlank()) return
        val command = parseWorkspaceCommand(input.text)
        setInput("")
        focus.clearFocus()
        if (command == null) feedback = R.string.craka_cli_unknown else execute(command)
    }

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 920.dp).fillMaxWidth().verticalScroll(scrollState)
                .padding(horizontal = 10.dp, vertical = 8.dp).background(CliBackground)
                .border(1.dp, CliLine).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            CrakaText("CRAKA OS / ARCH LINUX ARM", color = CliGreen, mono = true, bold = true, size = 17)
            CrakaText(stringResource(status), color = if (running) CliGreen else CliMuted, mono = true, size = 13)
            reading?.let { sample ->
                val data = sample.device
                val ram = Formatter.formatShortFileSize(context, (data.total - data.available).coerceAtLeast(0))
                val total = Formatter.formatShortFileSize(context, data.total)
                CrakaText("RAM $ram / $total · CPU ${data.cpus} cores", color = CliInk, mono = true, size = 12)
                val battery = data.battery.takeIf { it in 0..100 }?.let { "$it%" } ?: "—"
                val temp = sample.batteryTemperature?.let { "${it}°C" } ?: "—"
                CrakaText("BAT $battery · BAT TEMP $temp", color = CliInk, mono = true, size = 12)
            }
            CrakaText("AI ${loaded ?: "—"} · ${senkoMode(senkoPrefs(context)).name}", color = CliGreen, mono = true, size = 12)
            CrakaText(stringResource(R.string.craka_cli_intro), color = CliMuted, mono = true, size = 12)
            if (senkoWidgetEnabled()) {
                Spacer(Modifier.height(6.dp))
                SenkoDesktopWidget(runtime, Modifier.fillMaxWidth(), cli = true)
            }
            CliHeading(R.string.craka_cli_prompt)
            lastCommand?.let { CrakaText("craka:~> $it", color = CliGreen, mono = true, size = 12) }
            feedback?.let { CrakaText(stringResource(it), color = CliMuted, mono = true, size = 12) }
            if (showHistory) {
                if (history.isEmpty()) CrakaText("—", color = CliMuted, mono = true)
                for ((index, token) in history.withIndex()) CrakaText("${index + 1}  $token", color = CliInk, mono = true, size = 12)
            }
            Row(Modifier.fillMaxWidth().border(1.dp, CliLine).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CrakaText("craka:~>", color = CliGreen, bold = true, mono = true, size = 13)
                BasicTextField(input, { if (it.text.length <= 80 && it.text.none(Char::isISOControl)) { input = it; historyIndex = -1 } },
                    Modifier.weight(1f).heightIn(min = 48.dp).onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false
                        else when (event.key) {
                            Key.Tab -> { complete(); true }
                            Key.DirectionUp -> { recall(true); true }
                            Key.DirectionDown -> { recall(false); true }
                            else -> false
                        }
                    },
                    singleLine = true, textStyle = TextStyle(color = CliInk, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    cursorBrush = SolidColor(CliGreen), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) {
                        if (input.text.isBlank()) CrakaText("help", color = CliMuted, mono = true, size = 13)
                        field()
                    } })
                Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { submit() }.padding(9.dp), contentAlignment = Alignment.Center) {
                    CrakaText(stringResource(R.string.craka_cli_run), color = CliGreen, mono = true, bold = true, size = 12)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CliKey("TAB", Modifier.weight(1f)) { complete() }
                CliKey("↑", Modifier.weight(1f)) { recall(true) }
                CliKey("↓", Modifier.weight(1f)) { recall(false) }
            }
            val suggestions = workspaceCompletions(input.text).take(6)
            if (suggestions.isNotEmpty()) for (token in suggestions) {
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { setInput(token) }, contentAlignment = Alignment.CenterStart) {
                    CrakaText("  $token", color = CliGreen, mono = true, size = 12)
                }
            }
            CliCommandRow(WorkspaceCommand.Help) { showCommands = !showCommands }
            if (showCommands) {
                CliHeading(R.string.craka_cli_system)
                for (command in listOf(WorkspaceCommand.Status, WorkspaceCommand.Diagnostics, WorkspaceCommand.Terminal, WorkspaceCommand.Start, WorkspaceCommand.Setup, WorkspaceCommand.Files, WorkspaceCommand.Apps))
                    CliCommandRow(command) { execute(command) }
                CliHeading(R.string.craka_desk_services)
                for (command in listOf(WorkspaceCommand.Ssh, WorkspaceCommand.Sftp, WorkspaceCommand.Monitor, WorkspaceCommand.Network, WorkspaceCommand.Infra))
                    CliCommandRow(command) { execute(command) }
                CliHeading(R.string.craka_ai)
                for (command in listOf(WorkspaceCommand.Ai, WorkspaceCommand.Agent, WorkspaceCommand.OpenCode, WorkspaceCommand.Senko)) CliCommandRow(command) { execute(command) }
                CliHeading(R.string.craka_desk_projects)
                if (running && resumed && projects.isNotEmpty()) for (project in projects) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) {
                        val path = shellQuote("$PROJECT_PATH/$project")
                        runtime.terminal("cd -- $path && exec bash -l", project)
                    }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        CrakaText("cd", color = CliGreen, mono = true, bold = true)
                        CrakaText(project, Modifier.weight(1f), color = CliInk, mono = true, maxLines = 2)
                    }
                } else CrakaText(stringResource(R.string.craka_desk_projects_hint), color = CliMuted, mono = true, size = 12)
                CliCommandRow(WorkspaceCommand.Git) { execute(WorkspaceCommand.Git) }
                CliCommandRow(WorkspaceCommand.History) { execute(WorkspaceCommand.History) }
                CliCommandRow(WorkspaceCommand.Clear) { execute(WorkspaceCommand.Clear) }
            }
        }
    }
}

@Composable
private fun CliHeading(label: Int) {
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(CliLine))
    CrakaText("# " + stringResource(label), color = CliMuted, mono = true, size = 12, bold = true)
}

@Composable
private fun CliCommandRow(command: WorkspaceCommand, run: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = run).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CrakaText("> " + command.token, Modifier.widthIn(min = 90.dp, max = 116.dp), color = CliGreen, mono = true, size = 13, bold = true)
        CrakaText(stringResource(command.label), Modifier.weight(1f), color = CliInk, mono = true, size = 12, maxLines = 3)
    }
}

@Composable
private fun CliKey(label: String, modifier: Modifier, action: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).border(1.dp, CliLine).clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) {
        CrakaText(label, color = CliGreen, mono = true, size = 13)
    }
}
