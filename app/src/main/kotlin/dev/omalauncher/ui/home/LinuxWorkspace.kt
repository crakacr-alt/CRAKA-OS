package dev.omalauncher.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.craka.CrakaActivity
import dev.omalauncher.craka.CrakaText
import dev.omalauncher.craka.Ink
import dev.omalauncher.craka.Mint
import dev.omalauncher.craka.Muted
import dev.omalauncher.craka.PROJECT_PATH
import dev.omalauncher.craka.projectDirectories
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val deskBackground = Color(0xFF0D171D)
private val deskSurface = Color(0xF51B2A32)
private val deskEdge = Color(0x664F6870)
private val deskOrange = Color(0xFFFFBD99)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LinuxWorkspace(runtime: Runtime, state: LauncherState, modifier: Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val phase = linuxPhase(runtime)
    val running = runtime.linuxRunning
    val projects by produceState(emptyList(), running) {
        if (running) value = withContext(Dispatchers.IO) {
            runCatching { projectDirectories(runtime.proot.home).take(4).map { it.name } }.getOrDefault(emptyList())
        }
    }

    fun terminal() {
        runtime.terminal(null, resources.getString(R.string.craka_terminal))
    }

    fun tool(route: String) {
        CrakaActivity.open(context, route)
    }

    val workspace = @Composable {
        DeskCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(15.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF31584B), Color(0xFF1E3733))))
                        .padding(horizontal = 13.dp, vertical = 12.dp),
                ) {
                    CrakaText(stringResource(R.string.craka_desk_shell_mark), size = 20, color = Mint, bold = true, mono = true)
                }
                Column(Modifier.weight(1f)) {
                    CrakaText(stringResource(R.string.craka_desk_arch), size = 21, bold = true, maxLines = 1)
                    val status = when {
                        running -> R.string.craka_desk_running
                        phase == LinuxPhase.Stopped -> R.string.craka_desk_stopped
                        phase == LinuxPhase.Installing || phase == LinuxPhase.Checking -> R.string.craka_wait
                        else -> R.string.craka_desk_setup
                    }
                    CrakaText(stringResource(status), color = if (running) Mint else Muted, size = 13, mono = true)
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val terminalLabel = if (running) R.string.craka_terminal_short else if (phase == LinuxPhase.Stopped) R.string.home_start_linux else R.string.craka_linux_setup
                DeskAction(terminalLabel, Modifier.fillMaxWidth(), prominent = true) {
                    when {
                        running -> terminal()
                        phase == LinuxPhase.Stopped -> runtime.startLinux()
                        else -> state.show(SettingsPage.Linux)
                    }
                }
                DeskAction(R.string.craka_files, Modifier.widthIn(min = 120.dp).weight(1f)) { runtime.openFiles() }
                DeskAction(R.string.craka_apps_short, Modifier.widthIn(min = 120.dp).weight(1f)) { state.open() }
            }
        }
        DeskCard {
            CrakaText(stringResource(R.string.craka_desk_projects), size = 15, bold = true)
            if (projects.isNotEmpty()) for (project in projects) {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp)).background(deskBackground)
                        .clickable(role = Role.Button) {
                            val path = shellQuote("$PROJECT_PATH/$project")
                            runtime.terminal("cd -- $path && exec bash -l", project)
                        }.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                ) { CrakaText(project, mono = true, maxLines = 1, color = Mint, size = 12) }
            } else {
                CrakaText(stringResource(R.string.craka_desk_projects_hint), color = Muted, mono = true, size = 12)
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeskAction(R.string.craka_git, Modifier.widthIn(min = 120.dp).weight(1f)) { tool(CrakaActivity.GIT) }
                DeskAction(R.string.craka_auto_open, Modifier.widthIn(min = 160.dp).weight(1f)) { CrakaActivity.open(context, CrakaActivity.AI, reviewTask = true) }
            }
        }
    }

    val services = @Composable {
        DeskCard {
            CrakaText(stringResource(R.string.craka_desk_services), size = 15, bold = true)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeskAction(R.string.craka_servers, Modifier.widthIn(min = 120.dp).weight(1f)) { tool(CrakaActivity.SERVERS) }
                DeskAction(R.string.craka_sftp, Modifier.widthIn(min = 120.dp).weight(1f)) { tool(CrakaActivity.FILES) }
                DeskAction(R.string.craka_network, Modifier.widthIn(min = 120.dp).weight(1f)) { tool(CrakaActivity.NETWORK) }
            }
            DeskAction(R.string.craka_desk_docker, Modifier.fillMaxWidth()) { tool(CrakaActivity.INFRA) }
        }
        DeskCard {
            CrakaText(stringResource(R.string.craka_ai), size = 15, bold = true)
            CrakaText(stringResource(R.string.craka_desk_agent_hint), size = 12, color = Muted)
            DeskAction(R.string.craka_desk_open_console, Modifier.fillMaxWidth(), prominent = true) { tool(CrakaActivity.AI) }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 630.dp
        Column(
            Modifier.widthIn(max = 1120.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) { workspace() }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) { services() }
                }
            } else {
                workspace()
                services()
            }
        }
    }
}

@Composable
private fun DeskCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(21.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Brush.verticalGradient(listOf(deskSurface, Color(0xF5101C23))))
            .border(1.dp, deskEdge, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun DeskAction(label: Int, modifier: Modifier, prominent: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (prominent) Brush.linearGradient(listOf(Color(0xFF654938), Color(0xFF44352F))) else Brush.linearGradient(listOf(Color(0xFF2A3D44), Color(0xFF22323A))))
            .border(1.dp, if (prominent) Color(0x665A483D) else Color(0x334D6269), shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        CrakaText(stringResource(label), color = if (prominent) deskOrange else Ink, bold = true, size = 13)
    }
}
