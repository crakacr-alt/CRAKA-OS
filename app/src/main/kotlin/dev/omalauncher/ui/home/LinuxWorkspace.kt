package dev.omalauncher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import android.system.Os
import android.system.OsConstants
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.io.File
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
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import dev.omalauncher.BuildConfig
import dev.omalauncher.craka.CliAccent
import dev.omalauncher.craka.CliCyan
import dev.omalauncher.craka.CliBorder
import dev.omalauncher.craka.cliChrome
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

private val CliGreen = CliAccent
private val CliInk = Color(0xFFE4ECF6)
private val CliMuted = Color(0xFFA3B4C9)
private val CliLine = CliBorder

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

private data class CliReading(val device: CoreDevice, val batteryTemperature: Float?, val diskTotal: Long, val diskFree: Long, val cpu: CliCpuSample?)

internal fun cliUsage(used: Long, total: Long): Int? = if (total <= 0 || used !in 0..total) null else (used.toDouble() / total * 100).toInt().coerceIn(0, 100)

private fun cliReading(context: android.content.Context): CliReading {
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val raw = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
    val disk = StatFs(context.filesDir.path)
    val cpu = runCatching { File("/proc/stat").bufferedReader().use { parseCliCpu(it.readLine().orEmpty()) } }.getOrNull()
    return CliReading(coreDevice(context), raw.takeIf { it in -400..1000 }?.div(10f), disk.totalBytes, disk.availableBytes, cpu)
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
    var page by rememberSaveable { mutableStateOf(CliPage.System.name) }
    var lastCommand by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    var cpuUsage by remember { mutableStateOf<Int?>(null) }
    var cpuHistory by remember { mutableStateOf<List<Int?>>(emptyList()) }
    var ramHistory by remember { mutableStateOf<List<Int?>>(emptyList()) }
    val reading by produceState<CliReading?>(null, resumed, page) {
        var previous: CliCpuSample? = null
        cpuUsage = null
        cpuHistory = emptyList()
        ramHistory = emptyList()
        while (resumed && page in listOf(CliPage.System.name, CliPage.Processes.name)) {
            val sample = withContext(Dispatchers.IO) { runCatching { cliReading(context) }.getOrNull() }
            cpuUsage = cliCpuPercent(previous, sample?.cpu)
            previous = sample?.cpu
            cpuHistory = (cpuHistory + cpuUsage).takeLast(45)
            ramHistory = (ramHistory + sample?.device?.let { cliUsage(it.total - it.available, it.total) }).takeLast(45)
            value = sample
            delay(4_000)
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
            WorkspaceCommand.Help -> { showCommands = true; page = CliPage.Commands.name; feedback = R.string.craka_cli_help_text }
            WorkspaceCommand.Status -> { page = CliPage.System.name; feedback = status }
            WorkspaceCommand.Terminal -> if (running) runtime.terminal(null, resources.getString(R.string.craka_terminal))
                else feedback = R.string.craka_cli_start_first
            WorkspaceCommand.Start -> when {
                running -> feedback = R.string.craka_desk_running
                phase == LinuxPhase.Stopped -> runtime.startLinux()
                else -> state.show(SettingsPage.Linux)
            }
            WorkspaceCommand.Setup -> state.show(SettingsPage.Linux)
            WorkspaceCommand.Files -> runtime.openFiles()
            WorkspaceCommand.Apps -> { page = CliPage.Apps.name }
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
            WorkspaceCommand.Projects -> { page = CliPage.Projects.name }
            WorkspaceCommand.Clear -> { lastCommand = null; showCommands = false; showHistory = false; page = CliPage.System.name }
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
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (page == CliPage.System.name) {
                if (senkoWidgetEnabled()) {
                    SenkoDesktopWidget(runtime, Modifier.fillMaxWidth(), cli = true)
                }

                Column(Modifier.fillMaxWidth().cliChrome().padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (page == CliPage.Commands.name) CrakaText(stringResource(R.string.craka_cli_intro), color = CliMuted, mono = true, size = 11)
                lastCommand?.let { CrakaText("craka:~> $it", color = CliGreen, mono = true, size = 12) }
                feedback?.let { CrakaText(stringResource(it), color = CliMuted, mono = true, size = 12) }
                if (showHistory) {
                    if (history.isEmpty()) CrakaText("—", color = CliMuted, mono = true)
                    for ((index, token) in history.withIndex()) CrakaText("${index + 1}  $token", color = CliInk, mono = true, size = 12)
                }
                Row(Modifier.fillMaxWidth().cliChrome(control = true).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        CrakaText("[↵]", color = CliGreen, mono = true, bold = true, size = 12)
                    }
                }
                if (page == CliPage.Commands.name || input.text.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    CliKey("ai", Modifier.weight(1f)) { execute(WorkspaceCommand.Ai) }
                    CliKey("git", Modifier.weight(1f)) { execute(WorkspaceCommand.Git) }
                    CliKey("ssh", Modifier.weight(1f)) { execute(WorkspaceCommand.Ssh) }
                    CliKey("panel", Modifier.weight(1f)) { page = CliPage.Commands.name; showCommands = true }
                }
            }
            Row(Modifier.fillMaxWidth().cliChrome().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (tab in CliPage.entries) {
                    Box(Modifier.heightIn(min = 48.dp).cliChrome(focused = page == tab.name, control = true).clickable(role = Role.Tab) {
                        page = tab.name
                        if (tab == CliPage.Commands) showCommands = true
                    }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                        CrakaText("[${tab.token}]", color = if (page == tab.name) CliGreen else CliCyan, mono = true, size = 12, bold = page == tab.name)
                    }
                }
            }

            if (page == CliPage.System.name || page == CliPage.Processes.name) {
                val data = reading?.device
                val ramUsed = data?.let { (it.total - it.available).coerceAtLeast(0) }
                val disk = reading
                val cpu = cpuUsage
                val ram = data?.let { cliUsage(it.total - it.available, it.total) }
                val storage = disk?.let { cliUsage(it.diskTotal - it.diskFree, it.diskTotal) }
                val bat = data?.battery?.takeIf { it in 0..100 }
                val ramText = if (ramUsed != null && data != null) Formatter.formatShortFileSize(context, ramUsed) + "/" + Formatter.formatShortFileSize(context, data.total) else "—"
                val diskText = disk?.let { Formatter.formatShortFileSize(context, it.diskFree) + " free" } ?: "—"
                val batteryText = disk?.batteryTemperature?.let { "$it°C" } ?: "—"
                val cpuText = data?.let { "${it.cpus} cores" } ?: "—"
                Column(Modifier.fillMaxWidth().cliChrome().padding(9.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (page == CliPage.System.name) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            CliGauge("CPU", cpu, cpuText, Modifier.weight(1f))
                            CliGauge("RAM", ram, ramText, Modifier.weight(1f))
                            CliGauge("DISK", storage, diskText, Modifier.weight(1f))
                            CliGauge("BAT", bat, batteryText, Modifier.weight(1f), lowIsBad = true)
                        }
                    } else {
                        CliMeter("CPU", cpu, cpuText)
                        CliMeter("RAM", ram, ramText)
                        CliMeter("DISK", storage, diskText)
                        CliMeter("BAT", bat, batteryText, lowIsBad = true)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CliHistoryGraph("CPU · 3m", cpuHistory, CliCyan, Modifier.weight(1f))
                            CliHistoryGraph("RAM · 3m", ramHistory, Color(0xFFEAC66F), Modifier.weight(1f))
                        }
                    }
                }
                if (page == CliPage.System.name) Column(Modifier.fillMaxWidth().cliChrome().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    CrakaText("system@craka:~$ status", color = CliCyan, mono = true, size = 12)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Image(painterResource(R.drawable.ic_craka_app), contentDescription = null, modifier = Modifier.size(54.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            CrakaText("OS  CRAKA OS " + BuildConfig.VERSION_NAME, color = CliInk, mono = true, size = 12)
                            CrakaText("host  " + Build.MODEL, color = CliInk, mono = true, size = 12)
                            CrakaText("kernel  " + System.getProperty("os.version").orEmpty(), color = CliInk, mono = true, size = 11, maxLines = 2)
                            CrakaText("uptime  " + (SystemClock.elapsedRealtime() / 3600000) + "h", color = CliInk, mono = true, size = 12)
                            CrakaText(stringResource(status), color = if (running) CliGreen else CliMuted, mono = true, size = 12)
                            CrakaText("AI ${loaded ?: "—"} · ${senkoMode(senkoPrefs(context)).name}", color = CliGreen, mono = true, size = 11, maxLines = 2)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        for (color in listOf(Color(0xFFFF7391), Color(0xFFA8F478), Color(0xFFEAC66F), CliCyan, Color(0xFFA6A1EF), CliGreen)) {
                            Box(Modifier.width(20.dp).height(7.dp).background(color))
                        }
                    }
                }
            }
            if (page == CliPage.System.name) CliWeatherPanel(resumed)
            if (page != CliPage.System.name && page != CliPage.Processes.name && page != CliPage.Network.name && page != CliPage.Events.name) {
                Column(Modifier.fillMaxWidth().cliChrome().padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (page == CliPage.Commands.name) CrakaText(stringResource(R.string.craka_cli_intro), color = CliMuted, mono = true, size = 11)
                lastCommand?.let { CrakaText("craka:~> $it", color = CliGreen, mono = true, size = 12) }
                feedback?.let { CrakaText(stringResource(it), color = CliMuted, mono = true, size = 12) }
                if (showHistory) {
                    if (history.isEmpty()) CrakaText("—", color = CliMuted, mono = true)
                    for ((index, token) in history.withIndex()) CrakaText("${index + 1}  $token", color = CliInk, mono = true, size = 12)
                }
                Row(Modifier.fillMaxWidth().cliChrome(control = true).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        CrakaText("[↵]", color = CliGreen, mono = true, bold = true, size = 12)
                    }
                }
                if (page == CliPage.Commands.name || input.text.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                }

            }
            Column(Modifier.fillMaxWidth().cliChrome().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            when (page) {
                CliPage.System.name -> {
                    CliHeading(R.string.craka_cli_system)
                    for (command in listOf(WorkspaceCommand.Terminal, WorkspaceCommand.Diagnostics, WorkspaceCommand.Start))
                        CliCommandRow(command) { execute(command) }
                    CliHeading(R.string.craka_cli_history)
                    if (history.isEmpty()) CrakaText("—", color = CliMuted, mono = true)
                    for (token in history.takeLast(4).asReversed()) {
                        val command = parseWorkspaceCommand(token) ?: continue
                        CliCommandRow(command) { execute(command) }
                    }
                }
                CliPage.Processes.name -> CliProcessPanel(runtime, running, resumed)
                CliPage.Network.name -> CliNetworkPanel(resumed)
                CliPage.Events.name -> CliIncomingPanel(resumed)
                CliPage.Apps.name -> {
                    CliHeading(R.string.craka_apps_short)
                    for ((index, hit) in recentApps(runtime, 10).withIndex()) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { hit.open(runtime) },
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            CrakaText("[${index + 1}]", color = CliGreen, mono = true, size = 13)
                            CrakaText(hit.label, Modifier.weight(1f), color = CliInk, mono = true, size = 13, maxLines = 2)
                        }
                    }
                    CliKey(stringResource(R.string.craka_all), Modifier.fillMaxWidth()) { state.open() }
                }
                CliPage.Projects.name -> {
                    CliHeading(R.string.craka_desk_projects)
                    if (projects.isEmpty()) CrakaText(stringResource(R.string.craka_desk_projects_hint), color = CliMuted, mono = true, size = 12)
                    for (project in projects) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) {
                            runtime.terminal("cd -- " + shellQuote("$PROJECT_PATH/$project") + " && exec bash -l", project)
                        }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CrakaText("cd", color = CliGreen, mono = true, bold = true)
                            CrakaText(project, Modifier.weight(1f), color = CliInk, mono = true, maxLines = 2)
                        }
                    }
                    CliCommandRow(WorkspaceCommand.Git) { execute(WorkspaceCommand.Git) }
                }
            }
            if (page == CliPage.Commands.name && showCommands) {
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
}

@Composable
private fun CliHeading(label: Int) {
    Spacer(Modifier.height(10.dp))
    Box(Modifier.fillMaxWidth().height(1.dp).background(CliLine))
    CrakaText(":: " + stringResource(label), color = CliCyan, mono = true, size = 12, bold = true)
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
    Box(modifier.heightIn(min = 48.dp).cliChrome(control = true).clickable(role = Role.Button, onClick = action),
        contentAlignment = Alignment.Center) {
        CrakaText("[$label]", color = CliGreen, mono = true, size = 13)
    }
}

private fun metricColor(percent: Int?, lowIsBad: Boolean): Color = when {
    percent == null -> CliMuted
    (lowIsBad && percent <= 15) || (!lowIsBad && percent >= 90) -> Color(0xFFFF7391)
    (lowIsBad && percent <= 30) || (!lowIsBad && percent >= 70) -> Color(0xFFEAC66F)
    else -> CliGreen
}

@Composable
private fun CliGauge(label: String, percent: Int?, details: String, modifier: Modifier, lowIsBad: Boolean = false) {
    val color = metricColor(percent, lowIsBad)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.widthIn(max = 70.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                drawArc(CliLine, -90f, 360f, false, style = stroke)
                if (percent != null) drawArc(color, -90f, percent.coerceIn(0, 100) * 3.6f, false, style = stroke)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CrakaText(label, color = CliCyan, mono = true, size = 11)
                CrakaText(percent?.let { "$it%" } ?: "—", color = color, mono = true, size = 14, bold = true)
            }
        }
        CrakaText(details, color = CliMuted, mono = true, size = 10, maxLines = 2)
    }
}

@Composable
private fun CliMeter(label: String, percent: Int?, details: String, lowIsBad: Boolean = false) {
    val color = metricColor(percent, lowIsBad)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CrakaText(label, Modifier.width(38.dp), color = CliCyan, mono = true, size = 12)
        CrakaText(percent?.let { "$it%" } ?: "—", Modifier.width(40.dp), color = color, mono = true, size = 12)
        Box(Modifier.weight(1f).height(5.dp).background(CliLine)) {
            if (percent != null) Box(Modifier.fillMaxWidth(percent.coerceIn(0, 100) / 100f).height(5.dp).background(color))
        }
        CrakaText(details, Modifier.weight(1f), color = CliMuted, mono = true, size = 11, maxLines = 2)
    }
}

private enum class CliPage(val token: String) {
    System("system"), Processes("ps"), Network("net"), Events("inbox"), Apps("apps"), Projects("git"), Commands("help")
}

internal data class CliCpuSample(val total: Long, val idle: Long)

internal fun parseCliCpu(line: String): CliCpuSample? {
    val fields = line.trim().split(Regex("\\s+"))
    if (fields.firstOrNull() != "cpu") return null
    val times = fields.drop(1).take(8).map { it.toLongOrNull() ?: return null }
    if (times.size < 4 || times.any { it < 0 }) return null
    val total = times.fold(0L) { acc, time -> if (Long.MAX_VALUE - acc < time) return null else acc + time }
    return CliCpuSample(total, times[3] + (times.getOrNull(4) ?: 0L))
}

internal fun cliCpuPercent(previous: CliCpuSample?, current: CliCpuSample?): Int? {
    if (previous == null || current == null || current.total <= previous.total || current.idle < previous.idle) return null
    val total = current.total - previous.total
    val idle = current.idle - previous.idle
    if (idle > total) return null
    return ((total - idle).toDouble() / total * 100).toInt().coerceIn(0, 100)
}

internal data class CliProcess(val pid: Int, val rssKiB: Long, val name: String, val cpuAverage: Double? = null)

internal fun parseCliProcess(line: String): CliProcess? {
    val parts = line.trim().split(Regex("\\s+"), limit = 3)
    if (parts.size != 3) return null
    val pid = parts[0].toIntOrNull()?.takeIf { it > 0 } ?: return null
    val rss = parts[1].toLongOrNull()?.takeIf { it in 0..Long.MAX_VALUE / 1024 } ?: return null
    val name = parts[2].filterNot(Char::isISOControl).take(80)
    if (name.isBlank()) return null
    return CliProcess(pid, rss, name)
}

internal fun parseCliProcessCpu(line: String, cores: Int): CliProcess? {
    val fields = line.trim().split(Regex("\\s+"), limit = 4)
    if (fields.size != 4) return null
    val process = parseCliProcess(fields[0] + " " + fields[1] + " " + fields[3]) ?: return null
    val usage = fields[2].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 && cores > 0 && it <= cores * 100.0 }
    return process.copy(cpuAverage = usage?.div(cores))
}

private suspend fun cliProcessSnapshot(runtime: Runtime): List<CliProcess> = withContext(Dispatchers.IO) {
    val process = runtime.proot.process("timeout -k 1s 5s env LC_ALL=C ps -eo pid=,rss=,pcpu=,comm= --sort=-rss").redirectErrorStream(true).start()
    try {
        val rows = process.inputStream.bufferedReader().useLines { lines ->
            val rows = mutableListOf<CliProcess>()
            val cores = java.lang.Runtime.getRuntime().availableProcessors()
            for (line in lines) if (rows.size < 8) parseCliProcessCpu(line, cores)?.let(rows::add)
            rows
        }
        if (!process.waitFor(7, java.util.concurrent.TimeUnit.SECONDS) || process.exitValue() != 0) error("Process snapshot unavailable")
        rows
    } finally { if (process.isAlive) process.destroyForcibly() }
}

internal data class CliProcessTicks(val start: Long, val ticks: Long)

internal fun parseProcessTicks(stat: String): CliProcessTicks? {
    val end = stat.lastIndexOf(')')
    if (end < 0 || end + 2 >= stat.length) return null
    val f = stat.substring(end + 1).trim().split(Regex("\\s+"))
    val user = f.getOrNull(11)?.toLongOrNull() ?: return null
    val sys = f.getOrNull(12)?.toLongOrNull() ?: return null
    val start = f.getOrNull(19)?.toLongOrNull() ?: return null
    if (user < 0 || sys < 0 || start < 0 || user > Long.MAX_VALUE - sys) return null
    return CliProcessTicks(start, user + sys)
}

internal fun processIntervalCpu(before: CliProcessTicks?, after: CliProcessTicks?, elapsedMs: Long, hz: Long, cores: Int): Double? {
    if (before == null || after == null || before.start != after.start || after.ticks < before.ticks || elapsedMs <= 0 || hz <= 0 || cores <= 0) return null
    val pct = (after.ticks - before.ticks).toDouble() * 100_000.0 / elapsedMs / hz / cores
    return pct.takeIf { it.isFinite() && it in 0.0..100.0 }
}

private data class ProcessPoll(val rows: List<CliProcess>, val ticks: Map<Int, CliProcessTicks>, val time: Long, val hz: Long)
private suspend fun pollProcesses(runtime: Runtime): ProcessPoll {
    val rows = cliProcessSnapshot(runtime)
    return withContext(Dispatchers.IO) {
        val ticks = rows.mapNotNull { row ->
            runCatching { File("/proc/${row.pid}/stat").bufferedReader().use { parseProcessTicks(it.readLine().orEmpty()) } }
                .getOrNull()?.let { row.pid to it }
        }.toMap()
        ProcessPoll(rows, ticks, SystemClock.elapsedRealtime(), runCatching { Os.sysconf(OsConstants._SC_CLK_TCK) }.getOrDefault(-1L))
    }
}

@Composable
private fun CliProcessPanel(runtime: Runtime, running: Boolean, resumed: Boolean) {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<CliProcess>?>(null) }
    var live by remember { mutableStateOf<Map<Int, Double>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(running, resumed, refresh) {
        if (!running || !resumed) return@LaunchedEffect
        var previous: ProcessPoll? = null
        while (true) {
            busy = true
            try {
                val sample = pollProcesses(runtime)
                val old = previous
                live = if (old == null) emptyMap() else sample.rows.mapNotNull { row ->
                    processIntervalCpu(old.ticks[row.pid], sample.ticks[row.pid], sample.time - old.time, sample.hz,
                        java.lang.Runtime.getRuntime().availableProcessors())?.let { row.pid to it }
                }.toMap()
                rows = sample.rows.sortedByDescending { live[it.pid] ?: it.cpuAverage ?: -1.0 }
                previous = sample; failed = false
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { rows = null; live = emptyMap(); previous = null; failed = true }
            finally { busy = false }
            delay(4_000)
        }
    }
    CrakaText(":: ps · live", color = CliCyan, mono = true, bold = true, size = 13)
    if (!running) CrakaText(stringResource(R.string.craka_cli_start_first), color = CliMuted, mono = true)
    else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CliKey(if (busy) "..." else "refresh", Modifier.weight(1f)) { if (!busy) refresh++ }
            CliKey("btop", Modifier.weight(1f)) { runtime.terminal("btop; exec bash -l", "btop") }
            CliKey("htop", Modifier.weight(1f)) { runtime.terminal("htop; exec bash -l", "htop") }
        }
        if (failed) CrakaText(stringResource(R.string.craka_cli_process_unavailable), color = CliMuted, mono = true, size = 12)
        CrakaText(stringResource(R.string.craka_cli_cpu_note), color = CliMuted, mono = true, size = 10)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CrakaText("PID", Modifier.width(44.dp), color = CliMuted, mono = true, size = 11)
            CrakaText("COMMAND", Modifier.weight(1f), color = CliMuted, mono = true, size = 11)
            CrakaText("CPU", Modifier.width(59.dp), color = CliMuted, mono = true, size = 11)
            CrakaText("RAM", Modifier.width(57.dp), color = CliMuted, mono = true, size = 11)
        }
        for (row in rows.orEmpty()) {
            val current = live[row.pid]
            val percent = current ?: row.cpuAverage
            val color = metricColor(percent?.toInt(), false)
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    CrakaText(row.pid.toString(), Modifier.width(44.dp), color = CliCyan, mono = true, size = 11)
                    CrakaText(row.name, Modifier.weight(1f), color = CliInk, mono = true, size = 12, maxLines = 2)
                    CrakaText(percent?.let { (if (current == null) "~" else "") + String.format(java.util.Locale.ROOT, "%.1f%%", it) } ?: "—", Modifier.width(59.dp), color = color, mono = true, size = 11)
                    CrakaText(Formatter.formatShortFileSize(context, row.rssKiB * 1024), Modifier.width(57.dp), color = CliMuted, mono = true, size = 10)
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(CliLine)) {
                    if (percent != null) Box(Modifier.fillMaxWidth((percent / 100).toFloat().coerceIn(0f, 1f)).height(2.dp).background(color))
                }
            }
        }
    }
}

@Composable
private fun CliHistoryGraph(label: String, points: List<Int?>, color: Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CrakaText(label, color = CliMuted, mono = true, size = 10)
        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
            drawLine(CliLine, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f))
            val step = size.width / 44f
            for (i in 1 until points.size) {
                val a = points[i - 1] ?: continue
                val b = points[i] ?: continue
                val x = size.width - (points.size - 1 - i) * step
                drawLine(color, Offset(x - step, size.height * (1f - a / 100f)), Offset(x, size.height * (1f - b / 100f)), 1.5.dp.toPx())
            }
        }
    }
}
