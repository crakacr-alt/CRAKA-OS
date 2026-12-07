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
    Sftp("sftp", R.string.craka_sftp),
    Network("network", R.string.craka_network),
    Infra("infra", R.string.craka_desk_docker),
    Ai("ai", R.string.craka_desk_open_console),
    Git("git", R.string.craka_git),
    Agent("agent", R.string.craka_auto_open),
}

internal fun parseWorkspaceCommand(input: String): WorkspaceCommand? {
    val token = input.trim().lowercase(java.util.Locale.ROOT)
    return WorkspaceCommand.entries.firstOrNull { it.token == token }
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
    var input by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<Int?>(null) }
    val status = when {
        running -> R.string.craka_desk_running
        phase == LinuxPhase.Stopped -> R.string.craka_desk_stopped
        phase == LinuxPhase.Installing || phase == LinuxPhase.Checking -> R.string.craka_wait
        else -> R.string.craka_desk_setup
    }
    fun tool(route: String) = CrakaActivity.open(context, route)
    fun execute(command: WorkspaceCommand) {
        feedback = null
        when (command) {
            WorkspaceCommand.Help -> feedback = R.string.craka_cli_help_text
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
            WorkspaceCommand.Sftp -> tool(CrakaActivity.FILES)
            WorkspaceCommand.Network -> tool(CrakaActivity.NETWORK)
            WorkspaceCommand.Infra -> tool(CrakaActivity.INFRA)
            WorkspaceCommand.Ai -> tool(CrakaActivity.AI)
            WorkspaceCommand.Git -> tool(CrakaActivity.GIT)
            WorkspaceCommand.Agent -> CrakaActivity.open(context, CrakaActivity.AI, reviewTask = true)
        }
    }
    fun submit() {
        val command = parseWorkspaceCommand(input)
        input = ""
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
            CrakaText(stringResource(R.string.craka_cli_intro), color = CliMuted, mono = true, size = 12)
            if (senkoWidgetEnabled()) {
                Spacer(Modifier.height(6.dp))
                SenkoDesktopWidget(runtime, Modifier.fillMaxWidth(), cli = true)
            }
            CliHeading(R.string.craka_cli_system)
            for (command in listOf(WorkspaceCommand.Status, WorkspaceCommand.Terminal, WorkspaceCommand.Start, WorkspaceCommand.Setup, WorkspaceCommand.Files, WorkspaceCommand.Apps))
                CliCommandRow(command) { execute(command) }
            CliHeading(R.string.craka_desk_services)
            for (command in listOf(WorkspaceCommand.Ssh, WorkspaceCommand.Sftp, WorkspaceCommand.Network, WorkspaceCommand.Infra))
                CliCommandRow(command) { execute(command) }
            CliHeading(R.string.craka_ai)
            for (command in listOf(WorkspaceCommand.Ai, WorkspaceCommand.Agent)) CliCommandRow(command) { execute(command) }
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
            CliHeading(R.string.craka_cli_prompt)
            feedback?.let { CrakaText(stringResource(it), color = CliMuted, mono = true, size = 12) }
            Row(Modifier.fillMaxWidth().border(1.dp, CliLine).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CrakaText("craka:~>", color = CliGreen, bold = true, mono = true, size = 13)
                BasicTextField(input, { input = it.take(80).filterNot(Char::isISOControl) }, Modifier.weight(1f).heightIn(min = 48.dp),
                    singleLine = true, textStyle = TextStyle(color = CliInk, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                    cursorBrush = SolidColor(CliGreen), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) {
                        if (input.isBlank()) CrakaText("help", color = CliMuted, mono = true, size = 13)
                        field()
                    } })
                Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { submit() }.padding(9.dp), contentAlignment = Alignment.Center) {
                    CrakaText(stringResource(R.string.craka_cli_run), color = CliGreen, mono = true, bold = true, size = 12)
                }
            }
            CliCommandRow(WorkspaceCommand.Help) { execute(WorkspaceCommand.Help) }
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
