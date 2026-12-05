package dev.omalauncher.craka

import android.content.Context
import android.os.SystemClock
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun writeModelSettings(context: Context, settings: ModelSettings) {
    require(settings.uri() != null)
    context.getSharedPreferences("craka-personal", Context.MODE_PRIVATE).edit()
        .putString("local_model", settings.json().toString()).apply()
}

@Composable
internal fun CoreModelPanel(runtime: Runtime, selected: ModelSettings, select: (ModelSettings) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var stamp by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<List<CoreModel>?>(null) }
    var pendingRemove by remember { mutableStateOf<CoreModel?>(null) }
    val models by produceState(emptyList(), stamp, runtime.linuxRunning) {
        value = withContext(Dispatchers.IO) { CoreModels.all(context).map { it to it.installed(runtime.proot) } }
    }
    val device = remember(stamp) { coreDevice(context) }
    val recommended = coreCatalog.filter { it.id == "qwen3.5-0.8b" }

    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        progress = null
        note = null
        job = scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(220))
            } finally {
                stamp++
                busy = false
                progress = null
            }
        }
    }

    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) run {
            ensureCoreArch(runtime)
            installCoreEngine(context, runtime.proot)
            val model = CoreModels.import(context, runtime.proot, uri)
            select(ModelSettings(CORE_LLAMA_ENDPOINT, model.id))
            note = model.name
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Action(stringResource(R.string.craka_core_install), Modifier.weight(1.7f), highlight = true, enabled = !busy) {
                pending = recommended
            }
            Action(stringResource(R.string.craka_core_import), Modifier.weight(1f), enabled = !busy) {
                import.launch(arrayOf("application/octet-stream", "application/x-gguf", "*/*"))
            }
        }
        pending?.let { choice ->
            val total = choice.sumOf { it.bytes }
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(choice.joinToString(" + ") { it.name }, bold = true)
                CrakaText(
                    stringResource(R.string.craka_core_download_size, Formatter.formatFileSize(context, total)),
                    color = Muted,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Action(stringResource(R.string.craka_save), highlight = true) {
                        pending = null
                        run {
                            ensureCoreArch(runtime)
                            installCoreEngine(context, runtime.proot)
                            val target = choice.single()
                            var updatedAt = 0L
                            CoreModels.download(runtime.proot, target) { done, size ->
                                val now = SystemClock.elapsedRealtime()
                                if (done == size || now - updatedAt >= 200) {
                                    updatedAt = now
                                    scope.launch { if (busy) progress = done to size }
                                }
                            }
                            val setting = ModelSettings(CORE_LLAMA_ENDPOINT, target.id)
                            val result = CoreInference.complete(runtime, context, setting, listOf(Message("user", "Reply with OK.")), maxTokens = 24)
                            select(setting)
                            note = result.take(180)
                        }
                    }
                    Action(stringResource(android.R.string.cancel)) { pending = null }
                }
            }
        }
        progress?.let { (done, total) ->
            CrakaText(Formatter.formatFileSize(context, done) + " / " + Formatter.formatFileSize(context, total), mono = true, color = Mint)
        }
        if (busy) Action(stringResource(android.R.string.cancel)) { job?.cancel() }
        note?.let { CrakaText(it, mono = true, maxLines = 4) }
        Field(filter, { filter = it }, stringResource(R.string.craka_core_search))
        models.filter { (model, _) -> filter.isBlank() || model.name.contains(filter, ignoreCase = true) }.forEach { (model, installed) ->
            SurfaceCard(Modifier.fillMaxWidth(), color = ConsoleSurface) {
                CrakaText(model.name, bold = true, color = if (selected.onPhone && selected.model == model.id) Mint else Ink)
                val size = Formatter.formatFileSize(context, model.bytes)
                CrakaText(
                    listOf(model.quant, size, if (model.imported) "GGUF" else "Apache-2.0").joinToString(" · "),
                    color = Muted, mono = true, size = 12,
                )
                if (model.experimental) CrakaText(stringResource(R.string.craka_core_experimental), color = Violet, size = 12)
                if (installed) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Action(stringResource(R.string.craka_core_use), enabled = !busy && (selected.model != model.id || !selected.onPhone)) {
                            select(ModelSettings(CORE_LLAMA_ENDPOINT, model.id))
                        }
                        Action(stringResource(R.string.craka_core_test), enabled = !busy) {
                            run {
                                ensureCoreArch(runtime)
                                val result = CoreInference.complete(runtime, context, ModelSettings(CORE_LLAMA_ENDPOINT, model.id),
                                    listOf(Message("user", "Reply with OK.")), maxTokens = 24)
                                note = model.name + " · " + result.take(180)
                            }
                        }
                        Action(stringResource(R.string.craka_core_remove), enabled = !busy) { pendingRemove = model }
                    }
                } else if (model.url != null) {
                    Action(stringResource(R.string.craka_core_download), enabled = !busy && device.total >= model.bytes + CORE_GIB * 2) {
                        pending = listOf(model)
                    }
                }
                if (pendingRemove?.id == model.id) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Action(stringResource(R.string.craka_core_remove), highlight = true) {
                            pendingRemove = null
                            run {
                                CoreModels.remove(context, runtime.proot, model)
                                if (selected.onPhone && selected.model == model.id) {
                                    val replacement = withContext(Dispatchers.IO) {
                                        CoreModels.all(context).firstOrNull { it.installed(runtime.proot) }
                                    }
                                    select(ModelSettings(model = replacement?.id ?: LEGACY_MODEL_ID))
                                }
                            }
                        }
                        Action(stringResource(android.R.string.cancel)) { pendingRemove = null }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CorePcPanel(selected: ModelSettings, select: (ModelSettings) -> Unit) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var endpoint by remember { mutableStateOf(if (selected.onPhone) "" else selected.endpoint) }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var result by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    SurfaceCard(Modifier.fillMaxWidth(), color = ConsoleSurface) {
        CrakaText(stringResource(R.string.craka_core_pc), bold = true)
        Field(endpoint, { if (!busy) { endpoint = it; models = emptyList(); result = null } }, "http://192.168.1.20:11434/v1")
        Action(stringResource(R.string.craka_core_discover), enabled = !busy && endpoint.isNotBlank() && endpoint.trim().trimEnd('/') != CORE_LLAMA_ENDPOINT) {
            busy = true
            result = null
            scope.launch {
                try {
                    models = CoreInference.discover(endpoint)
                    result = resources.getString(R.string.craka_core_models_count, models.size)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    result = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(180))
                } finally {
                    busy = false
                }
            }
        }
        result?.let { CrakaText(it, color = Muted) }
        models.forEach { model ->
            Action(model, Modifier.fillMaxWidth(), highlight = selected.endpoint == endpoint.trim().trimEnd('/') && selected.model == model) {
                select(ModelSettings(endpoint.trim().trimEnd('/'), model))
            }
        }
    }
}
