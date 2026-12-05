package dev.omalauncher.craka

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CoreModelPicker(runtime: Runtime, current: ModelSettings, select: (ModelSettings) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var progress by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val models by produceState(emptyList(), revision, runtime.linuxRunning) {
        value = withContext(Dispatchers.IO) { CoreModels.all(context).map { it to it.installed(runtime.proot) } }
    }
    var remove by remember { mutableStateOf<CoreModel?>(null) }
    var endpoint by remember { mutableStateOf(if (current.onPhone) "" else current.endpoint) }
    var remoteModels by remember { mutableStateOf<List<String>>(emptyList()) }
    fun launch(action: suspend () -> Unit) {
        if (job?.isActive == true) return
        message = null
        job = scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(180))
            } finally {
                progress = null
                revision++
                job = null
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: android.net.Uri? ->
        if (uri != null) launch {
            val model = CoreModels.import(context, runtime.proot, uri)
            select(ModelSettings(CORE_LLAMA_ENDPOINT, model.id))
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrakaText(stringResource(R.string.assistant_models), bold = true, size = 18)
        if (!runtime.linuxRunning) Action(stringResource(R.string.assistant_model_arch)) {
            runtime.openSettings(SettingsPage.Linux)
        }
        Action(stringResource(R.string.assistant_model_import), enabled = runtime.linuxRunning && job == null) {
            importer.launch(arrayOf("application/octet-stream", "application/x-gguf", "*/*"))
        }
        for ((model, installed) in models) {
            val settings = ModelSettings(CORE_LLAMA_ENDPOINT, model.id)
            CrakaText(model.name + " · " + model.quant, bold = true, color = if (current == settings) Mint else Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (installed) {
                    Action(stringResource(R.string.assistant_model_select), enabled = job == null && current != settings) {
                        select(settings)
                    }
                    Action(stringResource(R.string.assistant_model_test), enabled = job == null && runtime.linuxRunning) {
                        launch {
                            message = CoreInference.complete(runtime, context, settings, listOf(Message("user", "Reply with OK.")), maxTokens = 24)
                        }
                    }
                } else if (model.url != null) {
                    val size = Formatter.formatFileSize(context, model.bytes)
                    Action(stringResource(R.string.assistant_model_get, size), enabled = runtime.linuxRunning && job == null) {
                        launch {
                            CoreModels.download(runtime.proot, model) { received, total -> scope.launch { if (job != null) progress = received to total } }
                        }
                    }
                }
            }
            if (installed && model.id != LEGACY_MODEL_ID) {
                Action(stringResource(if (remove == model) R.string.assistant_model_confirm_remove else R.string.assistant_memory_remove), enabled = job == null) {
                    if (remove != model) remove = model else {
                        remove = null
                        launch {
                            CoreModels.remove(context, runtime.proot, model)
                            if (current == settings) select(ModelSettings())
                        }
                    }
                }
            }
        }
        Field(endpoint, { endpoint = it.take(300); remoteModels = emptyList() }, stringResource(R.string.craka_endpoint), Modifier.fillMaxWidth())
        Action(stringResource(R.string.assistant_model_discover), enabled = job == null && endpoint.isNotBlank()) {
            launch { remoteModels = CoreInference.discover(endpoint) }
        }
        remoteModels.take(16).forEach { id ->
            Action(id) { select(ModelSettings(endpoint.trim().trimEnd('/'), id)) }
        }
        progress?.let { (received, total) ->
            CrakaText(Formatter.formatFileSize(context, received) + " / " + Formatter.formatFileSize(context, total), color = Mint)
        }
        if (job != null) Action(stringResource(android.R.string.cancel)) { job?.cancel() }
        message?.let { CrakaText(it, maxLines = 4) }
    }
}
