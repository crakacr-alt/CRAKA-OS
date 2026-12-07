package dev.omalauncher.craka

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jcraft.jsch.ChannelExec
import dev.omalauncher.R
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.io.OutputStream

internal enum class DeveloperTool(val route: String) {
    Servers(CrakaActivity.SERVERS), Monitor(CrakaActivity.MONITOR), Git(CrakaActivity.GIT), Diagnostics(CrakaActivity.SYSTEM),
    Network(CrakaActivity.NETWORK), Infrastructure(CrakaActivity.INFRA), Ai(CrakaActivity.AI)
}

internal fun developerToolRequest(input: String): DeveloperTool? {
    if (input.any(Char::isISOControl)) return null
    return when (normalizeAssistantText(input)) {
        "открой ssh", "открой серверы", "открой sftp", "open ssh", "open servers", "open sftp" -> DeveloperTool.Servers
        "открой мониторинг серверов", "покажи мониторинг сервера", "open server monitor" -> DeveloperTool.Monitor
        "открой диагностику", "open diagnostics" -> DeveloperTool.Diagnostics
        "открой git", "открой проекты git", "open git" -> DeveloperTool.Git
        "открой сетевые инструменты", "open network tools" -> DeveloperTool.Network
        "открой инфраструктуру", "open infrastructure" -> DeveloperTool.Infrastructure
        "открой craka ai", "open craka ai" -> DeveloperTool.Ai
        else -> null
    }
}

internal const val SERVER_STATUS_COMMAND = "set -e; LC_ALL=C; export LC_ALL; printf '=== UPTIME ===\\n'; uptime; printf '\\n=== MEMORY ===\\n'; free -m; printf '\\n=== DISK / ===\\n'; df -h /"

internal data class ServerSnapshot(val exitCode: Int, val report: String)

internal fun cleanServerReport(value: String): String =
    value.filter { it == '\n' || it == '\t' || (!it.isISOControl() && Character.getType(it) != Character.FORMAT.toInt()) }.take(16384)

private class StatusOutput : OutputStream() {
    private val data = ByteArrayOutputStream()
    @Synchronized override fun write(value: Int) { if (data.size() < 16384) data.write(value) }
    @Synchronized override fun write(bytes: ByteArray, offset: Int, count: Int) {
        data.write(bytes, offset, minOf(count, 16384 - data.size()))
    }
    @Synchronized fun report() = cleanServerReport(data.toByteArray().decodeToString())
}

internal suspend fun readServerSnapshot(profile: ServerProfile, secret: ServerSecret): ServerSnapshot =
    withContext(Dispatchers.IO) {
        withTimeout(30_000L) {
            val session = connectSsh(profile, secret)
            try {
                val channel = session.openChannel("exec") as ChannelExec
                val output = StatusOutput()
                try {
                    channel.setCommand(SERVER_STATUS_COMMAND)
                    channel.setOutputStream(output, true)
                    channel.setErrStream(output, true)
                    channel.connect(8_000)
                    while (!channel.isClosed) delay(100)
                    ServerSnapshot(channel.exitStatus, output.report())
                } finally { channel.disconnect() }
            } finally { session.disconnect() }
        }
    }

@Composable
internal fun ServerMonitorScreen(store: ProfileStore, openProfiles: () -> Unit) {
    val context = LocalContext.current
    val profiles by store.profiles.collectAsState()
    val active by store.active.collectAsState()
    var selectedId by remember { mutableStateOf(active) }
    val profile = profiles.firstOrNull { it.id == selectedId && it.connectable }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var report by remember { mutableStateOf<ServerSnapshot?>(null) }
    var failure by remember { mutableStateOf(false) }
    var checkedAt by remember { mutableStateOf<String?>(null) }
    val busy = job != null
    LaunchedEffect(profile) { job?.cancel(); job = null; report = null; failure = false; checkedAt = null }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        CrakaText(stringResource(R.string.craka_monitor_intro), color = Muted)
        for (candidate in profiles.filter { it.connectable }) {
            Action(candidate.label, Modifier.fillMaxWidth(), highlight = selectedId == candidate.id, enabled = !busy) {
                selectedId = candidate.id
                report = null
            }
        }
        Action(stringResource(R.string.craka_profiles), enabled = !busy, onClick = openProfiles)
        if (profile != null) {
            CrakaText(profile.host + ":" + profile.port, color = Mint, mono = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(stringResource(R.string.craka_monitor_refresh), highlight = true, enabled = !busy) {
                    report = null; failure = false; checkedAt = null
                    job = scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            val secret = withContext(Dispatchers.IO) { store.secret(profile.id) }
                            report = readServerSnapshot(profile, secret)
                            checkedAt = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date())
                        } catch (_: TimeoutCancellationException) { failure = true }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { failure = true }
                        finally { if (job === coroutineContext[Job]) job = null }
                    }
                    job?.start()
                }
                if (busy) Action(stringResource(R.string.craka_cancel)) { job?.cancel() }
            }
        }
        if (busy) CrakaText(stringResource(R.string.craka_wait), color = Muted)
        if (failure) CrakaText(stringResource(R.string.craka_monitor_failed), color = Pink)
        report?.let { result ->
            CrakaText(stringResource(R.string.craka_monitor_result, checkedAt.orEmpty(), result.exitCode), color = if (result.exitCode == 0) Mint else Pink)
            SelectionContainer { CrakaText(result.report.ifBlank { "—" }, mono = true, size = 13) }
        }
    }
}
