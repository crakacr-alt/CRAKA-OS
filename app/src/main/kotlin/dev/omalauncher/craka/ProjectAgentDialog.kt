package dev.omalauncher.craka

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProjectAgentDialog(
    runtime: Runtime,
    project: String,
    select: (String) -> Unit,
    task: String,
    edit: (String) -> Unit,
    busy: Boolean,
    error: String?,
    close: () -> Unit,
    run: (String, String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val clip = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf(emptyList<String>()) }
    var name by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf(false) }
    var cloudSettings by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val ready = runtime.linuxRunning
    LaunchedEffect(ready) {
        if (ready) {
            try {
                projects = withContext(Dispatchers.IO) { projectDirectories(runtime.proot.home).map { it.name } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                localError = true
            }
        }
    }

    Dialog(onDismissRequest = { if (!busy) close() }) {
        SurfaceCard(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            CrakaText(stringResource(R.string.craka_auto_title), color = Mint, size = 19, bold = true)
            Field(task, { edit(it.take(MAX_AGENT_TASK)) }, stringResource(R.string.craka_auto_draft),
                Modifier.fillMaxWidth().heightIn(max = 150.dp), lines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action(stringResource(R.string.craka_auto_manual), Modifier.weight(1f), enabled = !busy) {
                    clip.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.take(MAX_AGENT_TASK)?.let(edit)
                }
                Action(stringResource(R.string.craka_auto_chatgpt), Modifier.weight(1f), enabled = !busy && task.isNotBlank()) {
                    clip.setPrimaryClip(ClipData.newPlainText(resources.getString(R.string.craka_auto_draft), task))
                    context.openWeb("https://chatgpt.com/")
                }
            }
            if (ready) {
                CrakaText(stringResource(R.string.craka_auto_project), color = Muted)
                Column(Modifier.fillMaxWidth().heightIn(max = 126.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (candidate in projects) {
                        Action(candidate, Modifier.fillMaxWidth(), highlight = candidate == project, enabled = !busy) { select(candidate) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field(name, { name = it.take(120) }, stringResource(R.string.craka_auto_new_project), Modifier.weight(1f))
                    Action(stringResource(R.string.craka_auto_create), enabled = !busy && !creating && validProjectName(name.trim())) {
                        val folder = name.trim()
                        creating = true
                        localError = false
                        scope.launch {
                            try {
                                projects = withContext(Dispatchers.IO) {
                                    projectDirectory(runtime.proot.home, folder, create = true)
                                    projectDirectories(runtime.proot.home).map { it.name }
                                }
                                select(folder)
                                name = ""
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                localError = true
                            } finally {
                                creating = false
                            }
                        }
                    }
                }
                if (project !in projects) CrakaText(stringResource(R.string.craka_auto_choose), color = Muted)
            } else {
                CrakaText(stringResource(R.string.craka_auto_not_running), color = Muted)
                Action(stringResource(R.string.craka_linux_setup), enabled = !busy) { runtime.openSettings(SettingsPage.Linux) }
            }
            if (localError) CrakaText(stringResource(R.string.craka_auto_invalid), color = Pink)
            error?.let { CrakaText(it, color = Pink, maxLines = 4) }
            if (busy) CrakaText(stringResource(R.string.craka_wait), color = Muted)
            val canRun = ready && project in projects && task.isNotBlank() && !busy
            Action(stringResource(R.string.craka_auto_local), Modifier.fillMaxWidth(), highlight = true, enabled = canRun) {
                run(project, task.trim(), false)
            }
            CrakaText(stringResource(R.string.craka_auto_source), color = Muted, size = 12)
            Action(stringResource(R.string.craka_auto_cloud), Modifier.fillMaxWidth(), enabled = canRun) {
                if (runCatching { readCloudPlanner(context) }.getOrNull() == null) cloudSettings = true
                else run(project, task.trim(), true)
            }
            Action(stringResource(R.string.craka_auto_cloud_setup), Modifier.fillMaxWidth(), enabled = !busy) { cloudSettings = true }
        }
    }

    if (cloudSettings) {
        CloudSettingsDialog { cloudSettings = false }
    }
}

@Composable
private fun CloudSettingsDialog(close: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var model by remember {
        mutableStateOf(runCatching { readCloudPlanner(context) }.getOrNull()?.model ?: DEFAULT_CLOUD_MODEL)
    }
    var invalid by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { if (!saving) close() }) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(stringResource(R.string.craka_auto_cloud_setup), bold = true)
            CrakaText(stringResource(R.string.craka_auto_key_hint), color = Muted)
            Field(key, { key = it.take(256) }, stringResource(R.string.craka_auto_key), Modifier.fillMaxWidth(),
                transform = PasswordVisualTransformation(), password = true)
            Field(model, { model = it.take(81) }, stringResource(R.string.craka_auto_model), Modifier.fillMaxWidth())
            if (invalid) CrakaText(stringResource(R.string.craka_auto_invalid), color = Pink)
            Action(stringResource(R.string.craka_save), highlight = true, enabled = !saving) {
                val settings = CloudPlannerSettings(key.trim(), model.trim())
                if (settings.key.isNotBlank() && !settings.valid) {
                    invalid = true
                } else {
                    saving = true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { saveCloudPlanner(context, settings) }
                            close()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            invalid = true
                        } finally {
                            saving = false
                        }
                    }
                }
            }
        }
    }
}
