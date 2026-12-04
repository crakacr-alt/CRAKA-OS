package dev.omalauncher.craka

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var progress by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val installed by produceState(emptySet(), revision, runtime.linuxRunning) {
        value = withContext(Dispatchers.IO) { coreCatalog.filter { it.installed(runtime.proot) }.map { it.id }.toSet() }
    }
    fun launch(action: suspend () -> Unit) {
        if (job?.isActive == true) return
        message = null
        job = scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = context.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(180))
            } finally {
                progress = null
                revision++
                job = null
            }
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrakaText(stringResource(R.string.assistant_models), bold = true, size = 18)
        if (!runtime.linuxRunning) Action(stringResource(R.string.assistant_model_arch)) {
            runtime.openSettings(SettingsPage.Linux)
        }
        for (model in coreCatalog) {
            val settings = ModelSettings(CORE_LLAMA_ENDPOINT, model.id)
            CrakaText(model.name + " · " + model.quant, bold = true, color = if (current == settings) Mint else Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (model.id in installed) {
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
        }
        progress?.let { (received, total) ->
            CrakaText(Formatter.formatFileSize(context, received) + " / " + Formatter.formatFileSize(context, total), color = Mint)
        }
        if (job != null) Action(stringResource(android.R.string.cancel)) { job?.cancel() }
        message?.let { CrakaText(it, maxLines = 4) }
    }
}
