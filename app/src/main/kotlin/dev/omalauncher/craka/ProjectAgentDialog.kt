package dev.omalauncher.craka

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    repair: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val clip = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf(emptyList<String>()) }
    var gitProjects by remember { mutableStateOf(emptySet<String>()) }
    var name by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf(false) }
    var cloudSettings by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var checkTask by remember { mutableStateOf<Job?>(null) }
    var checkChoice by remember { mutableStateOf<ProjectCheck?>(null) }
    var report by remember(project, task) { mutableStateOf<ProjectCheckResult?>(null) }
    var checkError by remember(project, task) { mutableStateOf(false) }
    val checkpoints = remember(context) { ProjectCheckpointStore(context) }
    var checkpoint by remember(checkpoints) { mutableStateOf(checkpoints.read()) }
    var checkpointError by remember { mutableStateOf(false) }
    var verification by remember(checkpoints) { mutableStateOf(checkpoints.readVerification()) }
    var verifying by remember { mutableStateOf(false) }
    var verificationReview by remember { mutableStateOf<String?>(null) }
    var verificationFailure by remember { mutableStateOf<ProjectCheckResult?>(null) }
    val locked = busy || checkTask != null || creating
    val ready = runtime.linuxRunning
    fun startCheck(check: ProjectCheck) {
        if (locked || !ready || project !in projects) return
        report = null
        checkError = false
        val started = ProjectCheckpoint(project, task.trim(), check, ProjectCheckpointStage.Running)
        checkTask = scope.launch(start = CoroutineStart.LAZY) {
            var durable = false
            var finalState = started.copy(stage = ProjectCheckpointStage.Interrupted)
            try {
                durable = withContext(Dispatchers.IO) { checkpoints.write(started) }
                checkpointError = !durable
                if (durable) checkpoint = started
                val result = runProjectCheck(runtime.proot, project, check)
                report = result
                finalState = started.copy(stage = ProjectCheckpointStage.Finished, exitCode = result.exitCode)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                checkError = true
                finalState = started.copy(stage = ProjectCheckpointStage.Failed)
            } finally {
                try {
                    if (durable) {
                        val saved = withContext(NonCancellable + Dispatchers.IO) { checkpoints.write(finalState) }
                        checkpointError = !saved
                        if (saved) checkpoint = finalState
                    }
                } finally {
                    checkTask = null
                }
            }
        }
        checkTask?.start()
    }
    fun startVerification(start: ProjectVerification) {
        if (locked || !ready || start.project !in projects) return
        checkpointError = false
        checkError = false
        report = null
        verificationReview = null
        verificationFailure = null
        verifying = true
        checkTask = scope.launch(start = CoroutineStart.LAZY) {
            var acquired = false
            try {
                acquired = projectVerificationLock.tryLock()
                if (!acquired) {
                    checkError = true
                    return@launch
                }
                val result = runProjectVerification(start,
                    save = { checkpoint ->
                        val saved = withContext(Dispatchers.IO) { checkpoints.writeVerification(checkpoint) }
                        if (saved) verification = checkpoint else checkpointError = true
                        saved
                    },
                    execute = { check -> runProjectCheck(runtime.proot, start.project, check) },
                    onResult = { outcome -> if (outcome.exitCode != 0) verificationFailure = outcome },
                )
                verificationReview = reviewProjectVerification(runtime, context, result)
            } catch (e: CancellationException) {
                throw e
            } catch (_: VerificationWriteFailed) {
                checkpointError = true
            } catch (_: Exception) {
                checkError = true
            } finally {
                if (acquired) projectVerificationLock.unlock()
                verifying = false
                checkTask = null
            }
        }
        checkTask?.start()
    }

    LaunchedEffect(ready) {
        if (ready) {
            try {
                val (names, repos) = withContext(Dispatchers.IO) {
                    val directories = projectDirectories(runtime.proot.home)
                    directories.map { it.name } to directories.filter { it.resolve(".git").exists() }.map { it.name }.toSet()
                }
                projects = names
                gitProjects = repos
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                localError = true
            }
        }
    }

    Dialog(onDismissRequest = { if (!locked) close() }) {
        SurfaceCard(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CrakaText(stringResource(R.string.craka_auto_title), Modifier.weight(1f), color = Mint, size = 19, bold = true)
                CompanionIndicator(runtime, companionPose(
                    working = locked,
                    failed = checkError || error != null || report?.let { it.exitCode != 0 } == true,
                ))
            }
            Field(task, { if (!locked) edit(it.take(MAX_AGENT_TASK)) }, stringResource(R.string.craka_auto_draft),
                Modifier.fillMaxWidth().heightIn(max = 150.dp), lines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action(stringResource(R.string.craka_auto_manual), Modifier.weight(1f), enabled = !locked) {
                    clip.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.take(MAX_AGENT_TASK)?.let(edit)
                }
                Action(stringResource(R.string.craka_auto_chatgpt), Modifier.weight(1f), enabled = !locked && task.isNotBlank()) {
                    clip.setPrimaryClip(ClipData.newPlainText(resources.getString(R.string.craka_auto_draft), task))
                    context.openWeb("https://chatgpt.com/")
                }
            }
            if (ready) {
                CrakaText(stringResource(R.string.craka_auto_project), color = Muted)
                Column(Modifier.fillMaxWidth().heightIn(max = 126.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (candidate in projects) {
                        Action(candidate, Modifier.fillMaxWidth(), highlight = candidate == project, enabled = !locked) { select(candidate) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Field(name, { name = it.take(120) }, stringResource(R.string.craka_auto_new_project), Modifier.weight(1f))
                    Action(stringResource(R.string.craka_auto_create), enabled = !locked && !creating && validProjectName(name.trim())) {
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
            val canRun = ready && project in projects && task.isNotBlank() && !locked
            Action(stringResource(R.string.craka_auto_local), Modifier.fillMaxWidth(), highlight = true, enabled = canRun) {
                run(project, task.trim(), false)
            }
            CrakaText(stringResource(R.string.craka_auto_source), color = Muted, size = 12)
            Action(stringResource(R.string.craka_auto_cloud), Modifier.fillMaxWidth(), enabled = canRun) {
                if (runCatching { readCloudPlanner(context) }.getOrNull() == null) cloudSettings = true
                else run(project, task.trim(), true)
            }
            Action(stringResource(R.string.craka_auto_cloud_setup), Modifier.fillMaxWidth(), enabled = !locked) { cloudSettings = true }
            if (checkpointError) CrakaText(stringResource(R.string.project_checkpoint_unavailable), color = Pink)
            checkpoint?.let { saved ->
                CrakaText(stringResource(R.string.project_checkpoint_saved, saved.project), color = Muted)
                CrakaText(saved.check.command, mono = true)
                val previousCode = saved.exitCode
                CrakaText(
                    if (saved.stage == ProjectCheckpointStage.Finished && previousCode != null)
                        stringResource(R.string.project_checkpoint_previous, previousCode)
                    else stringResource(R.string.project_checkpoint_recheck),
                    color = Muted,
                )
                Action(stringResource(R.string.project_checkpoint_restore), enabled = !locked && ready && saved.project in projects) {
                    select(saved.project)
                    edit(saved.task)
                    checkChoice = saved.check
                }
                Action(stringResource(R.string.project_checkpoint_clear), enabled = !locked) {
                    checkTask = scope.launch(start = CoroutineStart.LAZY) {
                        try {
                            val cleared = withContext(Dispatchers.IO) { checkpoints.clear() }
                            checkpointError = !cleared
                            if (cleared) checkpoint = null
                        } finally {
                            checkTask = null
                        }
                    }
                    checkTask?.start()
                }
            }
            verification?.let { saved ->
                CrakaText(stringResource(R.string.project_checkpoint_saved, saved.project), color = Muted)
                for ((check, exitCode) in saved.outcomes) {
                    val status = if (exitCode == null) stringResource(R.string.assistant_council_timeout)
                        else stringResource(R.string.project_check_exit, exitCode)
                    CrakaText(stringResource(check.label), mono = true, size = 12)
                    CrakaText(status, color = if (exitCode == 0) Mint else Pink)
                }
                if (saved.stage == VerificationStage.Paused && saved.project in projects) {
                    Action(stringResource(R.string.project_verify_resume), enabled = ready && !locked) {
                        select(saved.project)
                        edit(saved.task)
                        startVerification(saved)
                    }
                }
                verificationReview?.let { CrakaText(it, size = 12) }
                verificationFailure?.let { failed ->
                    if (failed.output.isNotBlank()) CrakaText(failed.output, size = 12, maxLines = 12)
                    if (failed.exitCode != null && saved.project in projects) {
                        Action(stringResource(R.string.project_check_repair), enabled = ready && !locked) {
                            repair(saved.project, failed.repairPrompt(saved.task))
                        }
                    }
                }
            }
            if (verifying) {
                CrakaText(stringResource(R.string.craka_wait), color = Muted)
                Action(stringResource(R.string.project_verify_pause)) { checkTask?.cancel() }
            }
            if (ready && project in projects) {
                CrakaText(stringResource(R.string.project_checkpoint_info), color = Muted, size = 12)
                for (check in ProjectCheck.entries) {
                    Action(stringResource(check.label), enabled = !locked, highlight = checkChoice == check) { checkChoice = check }
                }
                checkChoice?.let { check ->
                    CrakaText(check.command, mono = true)
                    Action(stringResource(R.string.project_check_run), enabled = !locked) { startCheck(check) }
                    val plan = projectVerificationPlan(check, project in gitProjects)
                    CrakaText(stringResource(R.string.project_verify_plan), size = 12, color = Muted)
                    for (step in plan) CrakaText(step.command, mono = true, size = 12)
                    Action(stringResource(R.string.project_verify_run), enabled = !locked && task.isNotBlank()) {
                        startVerification(ProjectVerification(project, task.trim(), plan))
                    }
                }
                if (checkTask != null && !verifying) {
                    CrakaText(stringResource(R.string.craka_wait), color = Muted)
                    Action(stringResource(android.R.string.cancel)) { checkTask?.cancel() }
                }
                if (checkError) CrakaText(stringResource(R.string.files_failed), color = Pink)
                report?.let { result ->
                    val code = result.exitCode
                    CrakaText(if (code == null) stringResource(R.string.assistant_council_timeout)
                        else stringResource(R.string.project_check_exit, code),
                        color = if (code == 0) Mint else Pink)
                    if (result.output.isNotBlank()) {
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            CrakaText(result.output, mono = true)
                        }
                    }
                    if (code != null && code != 0) {
                        Action(stringResource(R.string.project_check_repair), enabled = !locked && task.isNotBlank()) {
                            repair(project, result.repairPrompt(task))
                        }
                    }
                }
            }
        }
    }

    if (cloudSettings) {
        CloudSettingsDialog { cloudSettings = false }
    }
}

private suspend fun reviewProjectVerification(runtime: Runtime, context: Context, result: ProjectVerification): String? {
    val settings = readModelSettings(context)
    if (!settings.onPhone) return null
    val summary = result.outcomes.joinToString("\n") { "${it.check.name}: ${it.exitCode ?: "timeout"}" }
    return try {
        withTimeoutOrNull(45_000) {
            CoreInference.complete(runtime, context, settings, listOf(
                Message("system", "Summarize these actual project check results for the user. Use the language of the task. " +
                    "Suggest a next verification or repair step if needed. Use only the given exit statuses. " +
                    "You cannot run commands or edit files in this turn."),
                Message("user", "Task: ${result.task.take(1200)}\nCheck results:\n$summary"),
            ), maxTokens = 300).take(2000)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun CloudSettingsDialog(close: () -> Unit) {
    val context = LocalContext.current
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
