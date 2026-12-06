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
import kotlinx.coroutines.flow.collect
import dev.omalauncher.terminal.TerminalCompletion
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
    repair: (String, String) -> Unit,
    repairTracked: (ProjectQueueItem, String) -> Unit,
    prepareRecent: Boolean = false,
    consumeRecent: () -> Unit = {},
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
    var checkTask by remember { mutableStateOf<Job?>(null) }
    var checkChoice by remember { mutableStateOf<ProjectCheck?>(null) }
    var report by remember(project, task, checkChoice) { mutableStateOf<ProjectCheckResult?>(null) }
    var checkError by remember(project, task, checkChoice) { mutableStateOf(false) }
    val checkpoints = remember(context) { ProjectCheckpointStore(context) }
    var checkpoint by remember(checkpoints) { mutableStateOf(checkpoints.read()) }
    var checkpointError by remember { mutableStateOf(false) }
    val queueStore = remember(context) { ProjectQueueStore(context) }
    var queue by remember(queueStore) { mutableStateOf<ProjectQueue?>(null) }
    var proposedPlan by remember(project, task) { mutableStateOf<LocalProjectPlan?>(null) }
    var planFailed by remember(project, task) { mutableStateOf(false) }
    var queueError by remember { mutableStateOf(false) }
    var queueReport by remember { mutableStateOf<Pair<ProjectQueueItem, ProjectCheckResult>?>(null) }
    val dialogBusy = busy || checkTask != null || creating
    val locked = dialogBusy || runtime.queuedRepairChecking ||
        queue?.items?.any { it.stage.ownsQueue } == true
    val ready = runtime.linuxRunning
    fun startCheck(check: ProjectCheck) {
        if (locked || checkTask != null || !ready || project !in projects) return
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
    fun requestRepair(result: ProjectCheckResult) {
        if (locked || checkTask != null || !ready || project !in projects ||
            result != report || result.check != checkChoice) return
        val requested = ProjectCheckpoint(
            project, task.trim(), result.check, ProjectCheckpointStage.Finished, result.exitCode,
        ).requestRepair() ?: run {
            checkpointError = true
            return
        }
        checkTask = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val saved = withContext(Dispatchers.IO) { checkpoints.write(requested) }
                checkpointError = !saved
                if (saved) {
                    checkpoint = requested
                    report = null
                    repair(requested.project, result.repairPrompt(requested.task))
                }
            } finally {
                checkTask = null
            }
        }
        checkTask?.start()
    }

    fun changeQueue(change: (ProjectQueue) -> ProjectQueue?) {
        if (locked || checkTask != null) return
        checkTask = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val changed = withContext(NonCancellable + Dispatchers.IO) { queueStore.change(change) }
                queueError = changed == null
                queue = changed ?: withContext(Dispatchers.IO) { queueStore.read() }
            } finally {
                checkTask = null
            }
        }
        checkTask?.start()
    }

    fun requestQueuedRepair(item: ProjectQueueItem, automatic: Boolean = false) {
        if (locked || checkTask != null || !ready || item.project !in projects ||
            (automatic && !runtime.canTrackProjectRepair)) return
        val fresh = queueReport?.takeIf { (attempt, _) ->
            attempt.id == item.id && attempt.attempts == item.attempts
        }?.second
        checkTask = scope.launch(start = CoroutineStart.LAZY) {
            var autoItem: ProjectQueueItem? = null
            var handedOff = false
            try {
                val changed = withContext(NonCancellable + Dispatchers.IO) {
                    if (automatic) queueStore.beginAutoRepair(item)?.also { state ->
                        autoItem = state.items.single { it.id == item.id }
                    }
                    else queueStore.change { it.requestRepair(item.id, item.attempts) }
                }
                queueError = changed == null
                if (changed != null) {
                    queue = changed
                    val saved = changed.items.single { it.id == item.id }
                    val prompt = saved.repairPrompt(fresh)
                    if (prompt == null) queueError = true
                    else {
                        queueReport = null
                        if (automatic) repairTracked(saved, prompt)
                        else repair(saved.project, prompt)
                        handedOff = true
                    }
                } else queue = withContext(Dispatchers.IO) { queueStore.read() }
            } finally {
                if (!handedOff) autoItem?.let { runtime.completeQueuedRepair(it, TerminalCompletion.Unavailable) }
                checkTask = null
            }
        }
        checkTask?.start()
    }

    fun preparePlan() {
        val selected = project
        val request = task.trim()
        if (locked || !ready || selected !in projects || request.isBlank()) return
        proposedPlan = null
        planFailed = false
        checkTask = scope.launch(start = CoroutineStart.LAZY) {
            try {
                check(!looksLikeSecret(request))
                val inventory = withContext(Dispatchers.IO) { readProjectInventory(runtime.proot.home, selected) }
                val steps = suggestLocalProjectSteps(runtime, context, request, inventory)
                proposedPlan = LocalProjectPlan(selected, request, inventory, steps)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                planFailed = true
            } finally {
                checkTask = null
            }
        }
        checkTask?.start()
    }

    fun runQueued(planned: List<ProjectQueueItem>, approved: LocalProjectPlan? = null) {
        if (locked || checkTask != null || !ready) return
        if (approved == null && (planned.isEmpty() || planned.any { it.project !in projects })) return
        if (approved != null && (approved.project != project || approved.task != task.trim() ||
                approved.project !in projects || approved.inventory.checks.isEmpty())) return
        queueReport = null
        report = null
        checkError = false
        checkTask = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val snapshot = if (approved == null) planned else {
                    val saved = withContext(Dispatchers.IO) { queueStore.change { it.enqueueApprovedPlan(approved) } }
                    if (saved == null) {
                        queueError = true
                        return@launch
                    }
                    queue = saved
                    proposedPlan = null
                    saved.batchPlan()
                }
                val outcome = runProjectQueueBatch(
                    planned = snapshot,
                    ready = { item -> runtime.linuxRunning && item.project in projects },
                    claim = { item -> withContext(Dispatchers.IO) { queueStore.claim(item) } },
                    finish = { item, code, interrupted ->
                        withContext(Dispatchers.IO) { queueStore.finish(item, code, interrupted) }
                    },
                    execute = { item -> runProjectCheck(runtime.proot, item.project, item.check) },
                    onState = { queue = it },
                    onReport = { item, result -> queueReport = item to result },
                )
                queueError = outcome == ProjectQueueBatchResult.Unavailable
            } finally {
                try {
                    val latest = withContext(NonCancellable + Dispatchers.IO) { queueStore.read() }
                    queue = latest
                    if (latest == null) queueError = true
                } finally {
                    checkTask = null
                }
            }
        }
        checkTask?.start()
    }

    LaunchedEffect(prepareRecent, ready, locked, projects, queue != null, project) {
        if (!prepareRecent || !ready || locked || queue == null || projects.isEmpty()) return@LaunchedEffect
        if (project.isBlank()) {
            val recent = recentAssistantProject(projects, requireNotNull(queue))
            if (recent == null) consumeRecent() else select(recent)
            return@LaunchedEffect
        }
        consumeRecent()
        preparePlan()
    }

    LaunchedEffect(queueStore) {
        queueStore.updates.collect {
            queue = withContext(Dispatchers.IO) { queueStore.read() }
            queueError = queue == null
        }
    }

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

    Dialog(onDismissRequest = { if (!dialogBusy) close() }) {
        SurfaceCard(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CrakaText(stringResource(R.string.craka_auto_title), Modifier.weight(1f), color = Mint, size = 19, bold = true)
                CompanionIndicator(runtime, companionPose(
                    working = locked,
                    failed = checkError || error != null || report?.let { it.exitCode != 0 } == true,
                ))
                Action(stringResource(R.string.craka_close), enabled = !dialogBusy, onClick = close)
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
                    if (saved.stage in setOf(ProjectCheckpointStage.Finished, ProjectCheckpointStage.RepairRequested) && previousCode != null)
                        stringResource(R.string.project_checkpoint_previous, previousCode)
                    else stringResource(R.string.project_checkpoint_recheck),
                    color = Muted,
                )
                if (saved.stage == ProjectCheckpointStage.RepairRequested) {
                    CrakaText(stringResource(R.string.project_checkpoint_repair_requested), color = Muted)
                }
                Action(stringResource(R.string.project_checkpoint_restore), enabled = !locked && ready && saved.project in projects) {
                    report = null
                    checkError = false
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
            if (checkTask != null) {
                CrakaText(stringResource(R.string.craka_wait), color = Muted)
                Action(stringResource(android.R.string.cancel)) { checkTask?.cancel() }
            }
            if (runtime.queuedRepairChecking) {
                Action(stringResource(android.R.string.cancel)) { runtime.cancelQueuedRepairCheck() }
            }
            if (ready && project in projects && task.isNotBlank()) {
                Action(stringResource(R.string.project_plan_prepare), enabled = !locked) { preparePlan() }
                if (planFailed) CrakaText(stringResource(R.string.project_plan_failed), color = Pink)
                proposedPlan?.let { plan ->
                    CrakaText(stringResource(R.string.project_plan_title), color = Mint, bold = true)
                    if (plan.inventory.paths.isNotEmpty()) CrakaText(plan.inventory.paths.joinToString("  /  "),
                        color = Muted, mono = true, size = 11)
                    for (step in plan.steps) CrakaText(step, size = 12)
                    if (plan.inventory.checks.isEmpty()) {
                        CrakaText(stringResource(R.string.project_plan_no_checks), size = 12)
                    } else {
                        for (check in plan.inventory.checks) CrakaText(check.command, mono = true, size = 12)
                        Action(stringResource(R.string.project_plan_approve), enabled = !locked &&
                            queue?.items?.none { it.stage in setOf(ProjectQueueStage.Queued, ProjectQueueStage.RepairRequested) } == true) {
                            runQueued(emptyList(), approved = plan)
                        }
                    }
                }
            }
            CrakaText(stringResource(R.string.project_queue_title), bold = true)
            if (queueError) CrakaText(stringResource(R.string.project_queue_unavailable), color = Pink)
            queue?.let { current ->
                val selected = checkChoice
                Action(stringResource(R.string.project_queue_add), enabled = !locked && ready &&
                    project in projects && task.isNotBlank() && selected != null && current.items.size < PROJECT_QUEUE_LIMIT) {
                    if (selected != null) changeQueue { it.enqueue(project, task, selected) }
                }
                val next = current.items.firstOrNull { it.stage == ProjectQueueStage.Queued }
                if (next != null) {
                    Action(stringResource(R.string.project_queue_run), enabled = !locked && ready &&
                        next.project in projects && current.items.none { it.stage.ownsQueue }) {
                        runQueued(listOf(next))
                    }
                }
                val batch = current.batchPlan()
                if (batch.size > 1) {
                    Action(stringResource(R.string.project_queue_run_batch, batch.size), Modifier.fillMaxWidth(),
                        enabled = !locked && ready && batch.all { it.project in projects }) {
                        runQueued(batch)
                    }
                }
                for (item in current.items) {
                    CrakaText(item.project, bold = true)
                    CrakaText(item.task, maxLines = 3)
                    for (step in item.planSteps) CrakaText(step, size = 12)
                    CrakaText(item.check.command, mono = true, size = 12)
                    val stageLabel = when (item.stage) {
                        ProjectQueueStage.Queued -> R.string.project_queue_queued
                        ProjectQueueStage.Running -> R.string.project_queue_running
                        ProjectQueueStage.Passed -> R.string.project_queue_passed
                        ProjectQueueStage.Failed -> R.string.project_queue_failed
                        ProjectQueueStage.Interrupted -> R.string.project_queue_interrupted
                        ProjectQueueStage.RepairRequested -> R.string.project_checkpoint_repair_requested
                        ProjectQueueStage.AutoRepair -> R.string.project_queue_auto_active
                    }
                    CrakaText(stringResource(R.string.project_queue_status, stringResource(stageLabel),
                        item.attempts, PROJECT_QUEUE_ATTEMPTS), color = Muted)
                    item.exitCode?.let { code ->
                        CrakaText(stringResource(R.string.project_checkpoint_previous, code), color = Muted)
                    }
                    for (attempt in item.attemptHistory) {
                        if (attempt.number == item.attempts && attempt.stage == item.stage && attempt.exitCode == item.exitCode) continue
                        val label = when {
                            attempt.interrupted -> R.string.project_queue_interrupted
                            attempt.exitCode == 0 -> R.string.project_queue_passed
                            else -> R.string.project_queue_failed
                        }
                        CrakaText(stringResource(R.string.project_queue_status, stringResource(label),
                            attempt.number, PROJECT_QUEUE_ATTEMPTS), color = Muted)
                        attempt.exitCode?.let { code ->
                            CrakaText(stringResource(R.string.project_checkpoint_previous, code), color = Muted)
                        }
                    }
                    if (item.stage == ProjectQueueStage.Failed && item.exitCode != null &&
                        item.exitCode != 0 && item.attempts < PROJECT_QUEUE_ATTEMPTS) {
                        Action(stringResource(R.string.project_check_repair), Modifier.fillMaxWidth(),
                            enabled = !locked && ready && item.project in projects &&
                                current.items.none { it.stage.ownsQueue }) {
                            requestQueuedRepair(item)
                        }
                        if (runtime.canTrackProjectRepair) {
                            Action(stringResource(R.string.project_queue_auto_repair), Modifier.fillMaxWidth(),
                                enabled = !locked && ready && item.project in projects &&
                                    current.items.none { it.stage.ownsQueue || it.stage == ProjectQueueStage.RepairRequested }) {
                                requestQueuedRepair(item, automatic = true)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.stage in setOf(ProjectQueueStage.Failed, ProjectQueueStage.Interrupted, ProjectQueueStage.RepairRequested) &&
                            item.attempts < PROJECT_QUEUE_ATTEMPTS) {
                            Action(stringResource(if (item.stage == ProjectQueueStage.RepairRequested)
                                R.string.project_queue_recheck_after_repair else R.string.project_queue_retry), enabled = !locked) {
                                changeQueue { it.retry(item.id) }
                            }
                        }
                        Action(stringResource(R.string.project_queue_remove), enabled = !locked &&
                            !item.stage.ownsQueue) {
                            changeQueue { it.remove(item.id) }
                        }
                    }
                }
            }
            if (ready && project in projects) {
                CrakaText(stringResource(R.string.project_checkpoint_info), color = Muted, size = 12)
                for (check in ProjectCheck.entries) {
                    Action(stringResource(check.label), enabled = !locked, highlight = checkChoice == check) { checkChoice = check }
                }
                checkChoice?.let { check ->
                    CrakaText(check.command, mono = true)
                    Action(stringResource(R.string.project_check_run), enabled = !locked) { startCheck(check) }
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
                            requestRepair(result)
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
