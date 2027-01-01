package dev.omalauncher.craka

import android.content.Context
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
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
import dev.omalauncher.linux.run
import dev.omalauncher.voice.ParakeetModel
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private enum class SetupComponent { Arch, OpenCodeReady, Engine, Lite, Large, Speech, LiteProbe, LargeProbe }

private data class SetupResult(val passed: Boolean, val error: String = "")

private class SetupJournal(context: Context) {
    private val prefs = context.getSharedPreferences("craka-assistant-setup-v1", Context.MODE_PRIVATE)

    val started get() = prefs.getBoolean("started", false)
    val speech get() = prefs.getBoolean("speech", true)
    val large get() = prefs.getBoolean("large", false)

    fun results() = SetupComponent.entries.mapNotNull { component ->
        if (!prefs.contains(component.name)) return@mapNotNull null
        val error = prefs.getString(component.name, "").orEmpty()
        component to SetupResult(error.isEmpty(), error)
    }.toMap()

    suspend fun begin(speech: Boolean, large: Boolean) = withContext(Dispatchers.IO) {
        save(prefs.edit().putBoolean("started", true).putBoolean("speech", speech).putBoolean("large", large)
            .remove(SetupComponent.LiteProbe.name).remove(SetupComponent.LargeProbe.name).commit())
    }

    suspend fun record(component: SetupComponent, result: SetupResult) = withContext(Dispatchers.IO) {
        save(prefs.edit().putString(component.name, result.error).commit())
    }

    private fun save(saved: Boolean) = check(saved) { "Could not save the installation checkpoint." }
}

private data class SetupTransfer(val done: Long, val total: Long, val perSecond: Long)

private class SetupTransferMeter(initial: Long) {
    private var lastBytes = initial
    private var lastTime = SystemClock.elapsedRealtime()

    fun sample(done: Long, total: Long): SetupTransfer? {
        val now = SystemClock.elapsedRealtime()
        val interval = now - lastTime
        if (interval < 500L && done < total) return null
        val speed = (done - lastBytes).coerceAtLeast(0L) * 1000L / interval.coerceAtLeast(1L)
        lastBytes = done
        lastTime = now
        return SetupTransfer(done, total, speed)
    }
}

@Composable
internal fun AssistantSetup(runtime: Runtime) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val linux by runtime.bootstrap.state.collectAsState()
    val lite = coreCatalog.first { it.id == DEFAULT_MODEL_ID }
    val large = coreCatalog.first { it.id == "qwen3.5-4b" }
    val speech = ParakeetModel.files
    val speechOwner = remember { Any() }
    val code = AGENTS.first { it.bin == "opencode" }
    val journal = remember(context) { SetupJournal(context) }
    var started by remember(journal) { mutableStateOf(journal.started) }
    var withSpeech by remember(journal) { mutableStateOf(journal.speech) }
    var withLarge by remember(journal) { mutableStateOf(journal.large) }
    var results by remember(journal) { mutableStateOf(journal.results()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf<SetupComponent?>(null) }
    val transfer = remember { MutableStateFlow<SetupTransfer?>(null) }
    val modelTransfer by transfer.collectAsState()
    var speechTransfer by remember { mutableStateOf<SetupTransfer?>(null) }
    LaunchedEffect(speech.downloading) {
        if (!speech.downloading) {
            speechTransfer = null
            return@LaunchedEffect
        }
        val meter = SetupTransferMeter(speech.done)
        while (speech.downloading) {
            delay(600)
            speechTransfer = meter.sample(speech.done, speech.size)
        }
    }
    val labels = buildMap {
        put(SetupComponent.Arch, stringResource(R.string.assistant_setup_arch))
        put(SetupComponent.OpenCodeReady, code.name)
        put(SetupComponent.Engine, stringResource(R.string.assistant_setup_engine))
        put(SetupComponent.Lite, lite.name)
        put(SetupComponent.LiteProbe, "${lite.name} · ${stringResource(R.string.assistant_model_test)}")
        if (withLarge) {
            put(SetupComponent.Large, large.name)
            put(SetupComponent.LargeProbe, "${large.name} · ${stringResource(R.string.assistant_model_test)}")
        }
        if (withSpeech) put(SetupComponent.Speech, stringResource(R.string.assistant_setup_speech))
    }
    val selectedModels = if (withLarge) listOf(lite, large) else listOf(lite)
    fun requiredBytes(): Long {
        val modelsRemaining = selectedModels.sumOf { it.remainingDownloadBytes(runtime.proot) }
        val speechRemaining = if (withSpeech) speech.remainingDownloadBytes(context) else 0L
        val reserve = if (runtime.bootstrap.isInstalled) CORE_GIB / 4 else 7 * CORE_GIB
        return modelsRemaining + speechRemaining + reserve
    }
    val fs = StatFs(context.filesDir.path).availableBytes
    val required = requiredBytes()
    val compatible = Build.SUPPORTED_ABIS.contains("arm64-v8a") && !coreDevice(context).lowMemory
    fun validResult(component: SetupComponent): SetupResult? {
        val result = results[component] ?: return null
        if (!result.passed) return result
        val present = when (component) {
            SetupComponent.Arch -> linux == LinuxState.Installed
            SetupComponent.OpenCodeReady -> linux == LinuxState.Installed && runtime.agents.isInstalled(code)
            SetupComponent.Engine -> File(runtime.proot.home, "$CORE_MODEL_HOME/$CORE_ENGINE_DIR/llama-server").canExecute()
            SetupComponent.Lite -> lite.installed(runtime.proot)
            SetupComponent.Large -> large.installed(runtime.proot)
            SetupComponent.Speech -> speech.downloaded(context)
            SetupComponent.LiteProbe, SetupComponent.LargeProbe -> {
                val model = if (component == SetupComponent.LiteProbe) lite else large
                linux == LinuxState.Installed && model.installed(runtime.proot) &&
                    File(runtime.proot.home, "$CORE_MODEL_HOME/$CORE_ENGINE_DIR/llama-server").canExecute()
            }
        }
        return result.takeIf { present }
    }
    val validResults = labels.keys.associateWith(::validResult)
    val passed = validResults.values.count { it?.passed == true }
    fun start() {
        if (!compatible || job != null) return
        val free = StatFs(context.filesDir.path).availableBytes
        val needed = requiredBytes()
        if (free < needed) {
            status = resources.getString(R.string.assistant_setup_space,
                Formatter.formatFileSize(context, needed), Formatter.formatFileSize(context, free))
            return
        }
        job = scope.launch {
            suspend fun checkComponent(component: SetupComponent, work: suspend () -> Unit): Boolean {
                current = component
                val result = try {
                    work()
                    SetupResult(true)
                } catch (_: TimeoutCancellationException) {
                    SetupResult(false, resources.getString(R.string.assistant_council_timeout))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SetupResult(false, e.localizedMessage?.take(240)?.takeIf { it.isNotBlank() }
                        ?: resources.getString(R.string.files_failed))
                }
                journal.record(component, result)
                results = results + (component to result)
                return result.passed
            }

            try {
                journal.begin(withSpeech, withLarge)
                results = results - SetupComponent.LiteProbe - SetupComponent.LargeProbe
                started = true
                status = null
                if (withSpeech && !speech.downloaded(context)) speech.download(context, speechOwner)
                val archReady = checkComponent(SetupComponent.Arch) { awaitSetupLinux(runtime) }
                if (archReady) {
                    checkComponent(SetupComponent.OpenCodeReady) {
                        val ready = setupOpenCode(
                            isInstalled = { runtime.agents.isInstalled(code) },
                            install = { runtime.agents.install(code) },
                            launches = {
                                withContext(Dispatchers.IO) {
                                    runtime.proot.run("timeout -k 5s 20s opencode --version </dev/null") == 0
                                }
                            },
                        )
                        check(ready) { resources.getString(R.string.linux_log_agent_failed, code.name) }
                    }
                    val engineReady = checkComponent(SetupComponent.Engine) { runtime.bootstrap.ensureCrakaEngine() }
                    for (model in selectedModels) {
                        val component = if (model.id == lite.id) SetupComponent.Lite else SetupComponent.Large
                        val modelReady = checkComponent(component) {
                            val meter = SetupTransferMeter(model.bytes - model.remainingDownloadBytes(runtime.proot))
                            try {
                                CoreModels.download(runtime.proot, model) { done, total ->
                                    meter.sample(done, total)?.let { transfer.value = it }
                                }
                            } finally {
                                transfer.value = null
                            }
                            check(model.installed(runtime.proot)) { model.name }
                        }
                        if (engineReady && modelReady) {
                            val probe = if (model.id == lite.id) SetupComponent.LiteProbe else SetupComponent.LargeProbe
                            checkComponent(probe) {
                                withTimeout(270_000L) {
                                    val reply = CoreInference.complete(runtime, context, ModelSettings(model = model.id),
                                        listOf(Message("user", "Reply with OK.")), maxTokens = 96, releaseAfter = true)
                                    requireSetupProbeReply(reply)
                                }
                            }
                        }
                    }
                }
                if (withSpeech) checkComponent(SetupComponent.Speech) {
                    while (speech.downloading) delay(250)
                    check(speech.downloaded(context)) {
                        speech.error ?: resources.getString(R.string.prompt_speech_not_downloaded)
                    }
                }
            } catch (e: CancellationException) {
                status = resources.getString(R.string.assistant_setup_paused)
                throw e
            } catch (e: Exception) {
                status = e.localizedMessage?.take(240) ?: resources.getString(R.string.files_failed)
            } finally {
                speech.cancelIfOwnedBy(speechOwner)
                current = null
                transfer.value = null
                job = null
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
            val resume = started && passed < labels.size
            Action(stringResource(if (resume) R.string.voice_resume else R.string.craka_setup_install),
                highlight = true, enabled = compatible && fs >= required && job == null, onClick = ::start)
            if (job != null) Action(stringResource(R.string.link_pause)) { job?.cancel(); speech.cancelIfOwnedBy(speechOwner) }
            status?.let { CrakaText(it, color = if (job == null && passed < labels.size) Pink else Mint) }
            if (started && passed == labels.size && job == null) CrakaText(stringResource(R.string.assistant_setup_ready), color = Mint)
        }
        if (started) SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(stringResource(R.string.assistant_setup_components, passed, labels.size), bold = true)
            for ((component, label) in labels) {
                val result = validResults[component]
                val detail = when {
                    component == current -> stringResource(R.string.craka_pack_working)
                    result?.passed == true -> stringResource(R.string.assistant_setup_passed)
                    result != null -> result.error
                    else -> stringResource(R.string.assistant_setup_pending)
                }
                CrakaText("$label · $detail", color = when {
                    result?.passed == true -> Mint
                    result != null -> Pink
                    else -> Blue
                })
            }
        }
        val working = linux as? LinuxState.Installing
        val error = linux as? LinuxState.Failed
        working?.let {
            CrakaText(it.step, color = Blue)
            it.progress?.let { ratio -> CrakaText(stringResource(R.string.assistant_setup_progress, (ratio * 100).toInt().coerceIn(0, 100))) }
        }
        error?.let { CrakaText(it.message, color = Pink) }
        for (progress in listOfNotNull(modelTransfer, speechTransfer)) {
            CrakaText(stringResource(R.string.assistant_setup_transfer,
                Formatter.formatFileSize(context, progress.done), Formatter.formatFileSize(context, progress.total),
                Formatter.formatFileSize(context, (progress.total - progress.done).coerceAtLeast(0)),
                Formatter.formatFileSize(context, progress.perSecond)))
        }
        val log = working?.log ?: error?.log
        if (!log.isNullOrEmpty()) SurfaceCard(Modifier.fillMaxWidth()) { CrakaText(log.takeLast(24).joinToString("\n"), mono = true) }
    }
}

private suspend fun awaitSetupLinux(runtime: Runtime) = withTimeout(40 * 60_000L) {
    if (runtime.linuxRunning) return@withTimeout
    val code = AGENTS.first { it.bin == "opencode" }
    when (runtime.bootstrap.state.first { it != LinuxState.Checking }) {
        LinuxState.NotInstalled -> runtime.installLinux(listOf(code))
        is LinuxState.Failed -> runtime.retryLinux()
        LinuxState.Installed -> runtime.startLinux()
        LinuxState.Removing -> error("Wait for Linux removal to finish before installing.")
        LinuxState.Checking, is LinuxState.Installing -> Unit
    }
    while (!runtime.linuxRunning) {
        val state = runtime.bootstrap.state.value
        if (state is LinuxState.Failed) {
            delay(900)
            if (runtime.bootstrap.state.value === state) error(state.message)
        }
        delay(500)
    }
}

internal fun requireSetupProbeReply(reply: String) {
    check(reply.any(Char::isLetterOrDigit)) { "The local model returned no usable text." }
}

internal suspend fun setupOpenCode(
    isInstalled: () -> Boolean,
    install: suspend () -> Boolean,
    launches: suspend () -> Boolean,
): Boolean {
    if (!isInstalled() && (!install() || !isInstalled())) return false
    return launches()
}
