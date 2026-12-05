package dev.omalauncher.craka

import android.os.Build
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.AGENTS
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.voice.ParakeetModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

@Composable
internal fun AssistantSetup(runtime: Runtime) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val linux by runtime.bootstrap.state.collectAsState()
    val models = coreCatalog.filter { it.url != null }
    val lite = models.first { it.id == DEFAULT_MODEL_ID }
    val large = models.first { it.id == "qwen3.5-4b" }
    val speech = ParakeetModel.files
    val speechOwner = remember { Any() }
    val code = AGENTS.first { it.bin == "opencode" }
    var withSpeech by remember { mutableStateOf(true) }
    var withLarge by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var transfer by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    val selectedModels = if (withLarge) listOf(lite, large) else listOf(lite)
    fun requiredBytes(): Long {
        val modelsRemaining = selectedModels.sumOf { it.remainingDownloadBytes(runtime.proot) }
        val speechRemaining = if (withSpeech) speech.remainingDownloadBytes(context) else 0L
        val reserve = if (runtime.bootstrap.state.value == LinuxState.Installed) CORE_GIB / 4 else 7 * CORE_GIB
        return modelsRemaining + speechRemaining + reserve
    }
    val fs = StatFs(context.filesDir.path).availableBytes
    val required = requiredBytes()
    val compatible = Build.SUPPORTED_ABIS.contains("arm64-v8a") && !coreDevice(context).lowMemory
    fun start() {
        if (!compatible || job != null) return
        val free = StatFs(context.filesDir.path).availableBytes
        val needed = requiredBytes()
        if (free < needed) {
            status = resources.getString(R.string.assistant_setup_space,
                Formatter.formatFileSize(context, needed), Formatter.formatFileSize(context, free))
            return
        }
        status = resources.getString(R.string.assistant_setup_arch)
        job = scope.launch {
            try {
                if (withSpeech && !speech.downloaded(context)) speech.download(context, speechOwner)
                withTimeout(22 * 60_000L) {
                    when (runtime.bootstrap.state.first { it != LinuxState.Checking }) {
                        LinuxState.NotInstalled -> runtime.installLinux(listOf(code))
                        is LinuxState.Failed -> runtime.retryLinux()
                        LinuxState.Installed -> if (!runtime.linuxRunning) runtime.startLinux()
                        else -> Unit
                    }
                    while (!runtime.linuxRunning) {
                        val state = runtime.bootstrap.state.value
                        if (state is LinuxState.Failed) {
                            delay(900)
                            if (runtime.bootstrap.state.value is LinuxState.Failed) error(state.message)
                        }
                        delay(500)
                    }
                    status = resources.getString(R.string.assistant_setup_code)
                    check(runtime.agents.isInstalled(code) || runtime.agents.install(code)) { "OpenCode installation did not finish." }
                    val engine = java.io.File(modelDir(runtime.proot), "$CORE_ENGINE_DIR/llama-server")
                    while (!engine.isFile) delay(500)
                    status = resources.getString(R.string.assistant_models)
                    for (model in selectedModels) {
                        CoreModels.download(runtime.proot, model) { done, total ->
                            scope.launch { if (job != null) transfer = done to total }
                        }
                    }
                    if (withSpeech) while (speech.downloading) delay(250)
                    status = resources.getString(if (withSpeech && !speech.downloaded(context)) R.string.assistant_setup_voice_failed else R.string.assistant_setup_ready)
                }
            } catch (_: TimeoutCancellationException) {
                status = resources.getString(R.string.assistant_council_timeout)
            } catch (e: kotlinx.coroutines.CancellationException) {
                status = resources.getString(R.string.assistant_setup_paused)
                throw e
            } catch (e: Exception) {
                status = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(200))
            } finally {
                job = null
                transfer = null
            }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(stringResource(R.string.assistant_setup_summary), bold = true)
            CrakaText(stringResource(R.string.assistant_setup_space, Formatter.formatFileSize(context, required), Formatter.formatFileSize(context, fs)),
                color = if (fs < required) Pink else Blue)
            if (!compatible) CrakaText(stringResource(R.string.craka_min_ram), color = Pink)
            Action(stringResource(R.string.assistant_setup_speech), highlight = withSpeech, enabled = job == null) { withSpeech = !withSpeech }
            Action(large.name, highlight = withLarge, enabled = job == null) { withLarge = !withLarge }
            Action(stringResource(R.string.craka_setup_install), highlight = true, enabled = compatible && fs >= required && job == null, onClick = ::start)
            if (job != null) Action(stringResource(R.string.assistant_council_pause)) { job?.cancel(); speech.cancelIfOwnedBy(speechOwner) }
            status?.let { CrakaText(it, color = Mint) }
        }
        val working = linux as? LinuxState.Installing
        val error = linux as? LinuxState.Failed
        working?.let {
            CrakaText(it.step, color = Blue)
            it.progress?.let { ratio -> CrakaText(stringResource(R.string.assistant_setup_progress, (ratio * 100).toInt().coerceIn(0, 100))) }
        }
        error?.let { CrakaText(it.message, color = Pink) }
        transfer?.let { (done, total) -> CrakaText(stringResource(R.string.assistant_voice_transfer,
            Formatter.formatFileSize(context, done), Formatter.formatFileSize(context, total))) }
        if (speech.downloading) CrakaText(stringResource(R.string.assistant_voice_transfer, speech.size(context, speech.done), speech.size(context, speech.size)))
        val log = working?.log ?: error?.log
        if (!log.isNullOrEmpty()) SurfaceCard(Modifier.fillMaxWidth()) { CrakaText(log.takeLast(24).joinToString("\n"), mono = true) }
    }
}
