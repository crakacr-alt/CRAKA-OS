package dev.omalauncher.craka

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import dev.omalauncher.terminal.TerminalCompletion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal const val PROJECT_QUEUE_LIMIT = 12
internal const val PROJECT_QUEUE_ATTEMPTS = 3

internal enum class ProjectQueueStage { Queued, Running, Passed, Failed, Interrupted, RepairRequested, AutoRepair;
    val ownsQueue get() = this == Running || this == AutoRepair
}

internal data class ProjectQueueAttempt(val number: Int, val exitCode: Int?, val interrupted: Boolean) {
    val stage get() = when {
        interrupted -> ProjectQueueStage.Interrupted
        exitCode == 0 -> ProjectQueueStage.Passed
        else -> ProjectQueueStage.Failed
    }
}

internal data class ProjectQueueItem(
    val id: String,
    val project: String,
    val task: String,
    val check: ProjectCheck,
    val stage: ProjectQueueStage = ProjectQueueStage.Queued,
    val attempts: Int = 0,
    val exitCode: Int? = null,
    val owner: String? = null,
    val planSteps: List<String> = emptyList(),
    val planBatchId: String? = null,
    val attemptHistory: List<ProjectQueueAttempt> = emptyList(),
) {
    fun valid(): Boolean = id.matches(queueId) && validProjectName(project) &&
        task.isNotBlank() && task.length <= MAX_AGENT_TASK &&
        !looksLikeSecret(project) && !looksLikeSecret(task) && validProjectPlanSteps(planSteps) &&
        (planBatchId == null || planBatchId.matches(queueId)) &&
        attempts in 0..PROJECT_QUEUE_ATTEMPTS &&
        attemptHistory.size <= attempts &&
        attemptHistory.all { it.number in 1..attempts && (!it.interrupted || it.exitCode == null) } &&
        attemptHistory.zipWithNext().all { (first, second) -> first.number < second.number } &&
        (stage != ProjectQueueStage.Queued || attempts < PROJECT_QUEUE_ATTEMPTS) &&
        (stage == ProjectQueueStage.Queued || attempts > 0) &&
        stage.ownsQueue == (owner != null) &&
        (owner == null || owner.matches(queueId)) &&
        (stage != ProjectQueueStage.Passed || exitCode == 0) &&
        (stage != ProjectQueueStage.Failed || exitCode != 0) &&
        (stage !in setOf(ProjectQueueStage.RepairRequested, ProjectQueueStage.AutoRepair) ||
            (exitCode != null && exitCode != 0 && attempts < PROJECT_QUEUE_ATTEMPTS)) &&
        (stage in setOf(ProjectQueueStage.Passed, ProjectQueueStage.Failed, ProjectQueueStage.RepairRequested, ProjectQueueStage.AutoRepair) || exitCode == null)

    fun repairPrompt(fresh: ProjectCheckResult? = null): String? {
        if (stage !in setOf(ProjectQueueStage.RepairRequested, ProjectQueueStage.AutoRepair) || exitCode == null) return null
        val matching = fresh?.takeIf { it.check == check && it.exitCode == exitCode }
        val result = matching ?: ProjectCheckResult(check, exitCode, "")
        val warning = if (matching == null)
            "The saved exit code is historical and command output was not retained. Reproduce the failure before proposing any edit. "
        else "The report came from the selected queue attempt; project contents may have changed. Recheck before proposing edits. "
        return warning + result.repairPrompt(task) +
            "\nReturn control to the user after the approved work. A separate fresh queue check is required; do not report the task as verified."
    }
}

private val queueId = Regex("[a-f0-9-]{36}")

internal data class ProjectQueue(val items: List<ProjectQueueItem> = emptyList()) {
    fun enqueue(project: String, task: String, check: ProjectCheck): ProjectQueue? {
        val item = ProjectQueueItem(UUID.randomUUID().toString(), project, task.trim(), check)
        if (!item.valid() || items.size >= PROJECT_QUEUE_LIMIT ||
            items.any { it.project == project && it.task == item.task && it.check == check &&
                it.stage in setOf(ProjectQueueStage.Queued, ProjectQueueStage.Running, ProjectQueueStage.RepairRequested, ProjectQueueStage.AutoRepair) }) return null
        return copy(items = items + item)
    }

    fun enqueueApprovedPlan(plan: LocalProjectPlan): ProjectQueue? {
        val checks = plan.inventory.checks
        if (checks.isEmpty() || checks.distinct() != checks ||
            !validProjectPlanSteps(plan.steps) ||
            items.any { it.stage.ownsQueue || it.stage in setOf(ProjectQueueStage.Queued, ProjectQueueStage.RepairRequested) }) return null
        var state = this
        for (check in checks) state = state.enqueue(plan.project, plan.task, check) ?: return null
        val batch = state.items.drop(items.size)
        val batchId = batch.first().id
        return copy(items = items + batch.map { item ->
            item.copy(planBatchId = batchId, planSteps = if (item.id == batchId) plan.steps else emptyList())
        })
    }

    fun batchPlan(): List<ProjectQueueItem> =
        if (items.any { it.stage.ownsQueue || it.stage == ProjectQueueStage.RepairRequested }) emptyList()
        else items.filter { it.stage == ProjectQueueStage.Queued }

    fun approvedChecksAfterRepair(attempt: ProjectQueueItem): List<ProjectQueueItem> {
        val batchId = attempt.planBatchId ?: return emptyList()
        val repaired = items.firstOrNull { it.id == attempt.id } ?: return emptyList()
        if (repaired.stage != ProjectQueueStage.Passed || repaired.attempts != attempt.attempts ||
            repaired.planBatchId != batchId || repaired.project != attempt.project || repaired.task != attempt.task) return emptyList()
        val ready = batchPlan()
        val remaining = ready.filter { it.planBatchId == batchId && it.project == attempt.project && it.task == attempt.task }
        return remaining.takeIf { ready.take(it.size) == it }.orEmpty()
    }

    fun claimExpected(expected: ProjectQueueItem, owner: String): ProjectQueue? =
        if (items.firstOrNull { it.stage == ProjectQueueStage.Queued } == expected) claim(expected.id, owner)
        else null

    fun claim(id: String, owner: String): ProjectQueue? {
        if (items.any { it.stage.ownsQueue }) return null
        val next = items.firstOrNull { it.stage == ProjectQueueStage.Queued } ?: return null
        if (next.id != id || next.attempts >= PROJECT_QUEUE_ATTEMPTS) return null
        val running = next.copy(stage = ProjectQueueStage.Running, attempts = next.attempts + 1, owner = owner)
        return replace(running).takeIf { running.valid() }
    }

    fun finish(id: String, owner: String, attempt: Int, exitCode: Int?, interrupted: Boolean): ProjectQueue? {
        val item = items.firstOrNull { it.id == id } ?: return null
        if (item.stage != ProjectQueueStage.Running || item.owner != owner || item.attempts != attempt) return null
        val result = ProjectQueueAttempt(attempt, if (interrupted) null else exitCode, interrupted)
        return replace(item.copy(stage = result.stage, exitCode = result.exitCode, owner = null,
            attemptHistory = item.attemptHistory + result))
    }

    fun requestRepair(id: String, attempt: Int): ProjectQueue? {
        if (items.any { it.stage.ownsQueue }) return null
        val item = items.firstOrNull { it.id == id } ?: return null
        if (item.stage != ProjectQueueStage.Failed || item.attempts != attempt ||
            item.exitCode == null || item.exitCode == 0 || item.attempts >= PROJECT_QUEUE_ATTEMPTS) return null
        return replace(item.copy(stage = ProjectQueueStage.RepairRequested))
    }

    fun beginAutoRepair(expected: ProjectQueueItem, owner: String): ProjectQueue? {
        if (items.any { it.stage.ownsQueue || it.stage == ProjectQueueStage.RepairRequested }) return null
        val item = items.firstOrNull { it.id == expected.id } ?: return null
        if (item != expected || item.stage != ProjectQueueStage.Failed ||
            item.exitCode == null || item.exitCode == 0 || item.attempts >= PROJECT_QUEUE_ATTEMPTS) return null
        val active = item.copy(stage = ProjectQueueStage.AutoRepair, owner = owner)
        return replace(active).takeIf { active.valid() }
    }

    fun completeAutoRepair(expected: ProjectQueueItem, owner: String, completion: TerminalCompletion): ProjectQueue? {
        val item = items.firstOrNull { it.id == expected.id } ?: return null
        if (item != expected || item.stage != ProjectQueueStage.AutoRepair || item.owner != owner) return null
        val next = if (completion == TerminalCompletion.Exited(0))
            item.copy(stage = ProjectQueueStage.Running, attempts = item.attempts + 1, exitCode = null)
        else item.copy(stage = ProjectQueueStage.Interrupted, owner = null, exitCode = null)
        return replace(next).takeIf { next.valid() }
    }

    fun retry(id: String): ProjectQueue? {
        val item = items.firstOrNull { it.id == id } ?: return null
        if (item.stage !in setOf(ProjectQueueStage.Failed, ProjectQueueStage.Interrupted, ProjectQueueStage.RepairRequested) ||
            item.attempts >= PROJECT_QUEUE_ATTEMPTS) return null
        if (items.any { it.id != id && it.project == item.project && it.task == item.task &&
                it.check == item.check && it.stage in setOf(ProjectQueueStage.Queued, ProjectQueueStage.Running, ProjectQueueStage.RepairRequested, ProjectQueueStage.AutoRepair) }) return null
        return copy(items = items.filterNot { it.id == id } + item.copy(
            stage = ProjectQueueStage.Queued, exitCode = null, owner = null,
        ))
    }

    fun remove(id: String): ProjectQueue? {
        val item = items.firstOrNull { it.id == id } ?: return null
        if (item.stage.ownsQueue) return null
        return copy(items = items.filterNot { it.id == id })
    }

    fun recover(owner: String): ProjectQueue = copy(items = items.map {
        if (it.stage.ownsQueue && it.owner != owner) {
            val history = if (it.stage == ProjectQueueStage.Running)
                it.attemptHistory + ProjectQueueAttempt(it.attempts, null, interrupted = true)
            else it.attemptHistory
            it.copy(stage = ProjectQueueStage.Interrupted, owner = null, exitCode = null, attemptHistory = history)
        } else it
    })

    private fun replace(item: ProjectQueueItem) = copy(items = items.map { if (it.id == item.id) item else it })

    fun encode(): String? {
        if (items.size > PROJECT_QUEUE_LIMIT || items.map { it.id }.toSet().size != items.size ||
            items.count { it.stage.ownsQueue } > 1 || items.any { !it.valid() }) return null
        val array = JSONArray()
        for (item in items) {
            array.put(JSONObject().put("id", item.id).put("project", item.project).put("task", item.task)
                .put("check", item.check.name).put("stage", item.stage.name).put("attempts", item.attempts)
                .put("exit", item.exitCode ?: JSONObject.NULL).put("owner", item.owner ?: JSONObject.NULL)
                .apply {
                    if (item.planSteps.isNotEmpty()) put("plan_steps", JSONArray(item.planSteps))
                    item.planBatchId?.let { put("plan_batch_id", it) }
                    if (item.attemptHistory.isNotEmpty()) put("attempt_history", JSONArray(item.attemptHistory.map { attempt ->
                        JSONObject().put("number", attempt.number).put("exit", attempt.exitCode ?: JSONObject.NULL)
                            .put("interrupted", attempt.interrupted)
                    }))
                })
        }
        return JSONObject().put("version", 1).put("items", array).toString()
    }

    companion object {
        fun decode(raw: String): ProjectQueue? = runCatching {
            require(raw.length <= PROJECT_QUEUE_LIMIT * (MAX_AGENT_TASK * 6 + 10_000))
            val json = JSONObject(raw)
            require(json.getInt("version") == 1)
            val array = json.getJSONArray("items")
            require(array.length() <= PROJECT_QUEUE_LIMIT)
            val queue = ProjectQueue(List(array.length()) { index ->
                val item = array.getJSONObject(index)
                ProjectQueueItem(
                    item.getString("id"), item.getString("project"), item.getString("task"),
                    ProjectCheck.valueOf(item.getString("check")), ProjectQueueStage.valueOf(item.getString("stage")),
                    item.getInt("attempts"), if (item.isNull("exit")) null else item.getInt("exit"),
                    if (item.isNull("owner")) null else item.getString("owner"),
                    if (item.has("plan_steps")) item.getJSONArray("plan_steps").let { steps ->
                        require(steps.length() <= MAX_PLAN_STEPS)
                        List(steps.length()) { steps.get(it) as String }
                    } else emptyList(),
                    if (item.has("plan_batch_id")) item.getString("plan_batch_id") else null,
                    if (item.has("attempt_history")) item.getJSONArray("attempt_history").let { history ->
                        require(history.length() <= PROJECT_QUEUE_ATTEMPTS)
                        List(history.length()) { index ->
                            val attempt = history.getJSONObject(index)
                            ProjectQueueAttempt(attempt.getInt("number"),
                                if (attempt.isNull("exit")) null else attempt.getInt("exit"),
                                attempt.getBoolean("interrupted"))
                        }
                    } else emptyList(),
                )
            })
            require(queue.encode() != null)
            queue
        }.getOrNull()
    }
}

internal class ProjectQueueStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("craka-project-checkpoint", Context.MODE_PRIVATE)

    private fun current(): ProjectQueue? {
        val raw = prefs.getString("queue_v1", null) ?: return ProjectQueue()
        return ProjectQueue.decode(raw)?.recover(processOwner)
    }

    val updates: StateFlow<Long> get() = revision

    fun read(): ProjectQueue? = synchronized(lock) { runCatching { current() }.getOrNull() }

    fun change(transform: (ProjectQueue) -> ProjectQueue?): ProjectQueue? = synchronized(lock) {
        runCatching {
            val next = current()?.let(transform) ?: return@runCatching null
            val raw = next.encode() ?: return@runCatching null
            if (prefs.edit().putString("queue_v1", raw).commit()) {
                revision.value += 1
                next
            } else null
        }.getOrNull()
    }

    fun claim(expected: ProjectQueueItem): ProjectQueue? = change { it.claimExpected(expected, processOwner) }
    fun beginAutoRepair(expected: ProjectQueueItem): ProjectQueue? = change { it.beginAutoRepair(expected, processOwner) }
    fun completeAutoRepair(expected: ProjectQueueItem, completion: TerminalCompletion): ProjectQueue? =
        change { it.completeAutoRepair(expected, processOwner, completion) }
    fun finish(item: ProjectQueueItem, exitCode: Int?, interrupted: Boolean): ProjectQueue? =
        change { it.finish(item.id, processOwner, item.attempts, exitCode, interrupted) }

    companion object {
        private val lock = Any()
        private val revision = MutableStateFlow(0L)
        private val processOwner = UUID.randomUUID().toString()
    }
}
