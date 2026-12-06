package dev.omalauncher.craka

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal const val PROJECT_QUEUE_LIMIT = 12
internal const val PROJECT_QUEUE_ATTEMPTS = 3

internal enum class ProjectQueueStage { Queued, Running, Passed, Failed, Interrupted }

internal data class ProjectQueueItem(
    val id: String,
    val project: String,
    val task: String,
    val check: ProjectCheck,
    val stage: ProjectQueueStage = ProjectQueueStage.Queued,
    val attempts: Int = 0,
    val exitCode: Int? = null,
    val owner: String? = null,
) {
    fun valid(): Boolean = id.matches(queueId) && validProjectName(project) &&
        task.isNotBlank() && task.length <= MAX_AGENT_TASK &&
        !looksLikeSecret(project) && !looksLikeSecret(task) &&
        attempts in 0..PROJECT_QUEUE_ATTEMPTS &&
        (stage != ProjectQueueStage.Queued || attempts < PROJECT_QUEUE_ATTEMPTS) &&
        (stage == ProjectQueueStage.Queued || attempts > 0) &&
        (stage == ProjectQueueStage.Running) == (owner != null) &&
        (owner == null || owner.matches(queueId)) &&
        (stage != ProjectQueueStage.Passed || exitCode == 0) &&
        (stage != ProjectQueueStage.Failed || exitCode != 0) &&
        (stage in setOf(ProjectQueueStage.Passed, ProjectQueueStage.Failed) || exitCode == null)
}

private val queueId = Regex("[a-f0-9-]{36}")

internal data class ProjectQueue(val items: List<ProjectQueueItem> = emptyList()) {
    fun enqueue(project: String, task: String, check: ProjectCheck): ProjectQueue? {
        val item = ProjectQueueItem(UUID.randomUUID().toString(), project, task.trim(), check)
        if (!item.valid() || items.size >= PROJECT_QUEUE_LIMIT ||
            items.any { it.project == project && it.task == item.task && it.check == check &&
                it.stage in setOf(ProjectQueueStage.Queued, ProjectQueueStage.Running) }) return null
        return copy(items = items + item)
    }

    fun claim(id: String, owner: String): ProjectQueue? {
        if (items.any { it.stage == ProjectQueueStage.Running }) return null
        val next = items.firstOrNull { it.stage == ProjectQueueStage.Queued } ?: return null
        if (next.id != id || next.attempts >= PROJECT_QUEUE_ATTEMPTS) return null
        val running = next.copy(stage = ProjectQueueStage.Running, attempts = next.attempts + 1, owner = owner)
        return replace(running).takeIf { running.valid() }
    }

    fun finish(id: String, owner: String, attempt: Int, exitCode: Int?, interrupted: Boolean): ProjectQueue? {
        val item = items.firstOrNull { it.id == id } ?: return null
        if (item.stage != ProjectQueueStage.Running || item.owner != owner || item.attempts != attempt) return null
        val stage = when {
            interrupted -> ProjectQueueStage.Interrupted
            exitCode == 0 -> ProjectQueueStage.Passed
            else -> ProjectQueueStage.Failed
        }
        return replace(item.copy(stage = stage, exitCode = if (interrupted) null else exitCode, owner = null))
    }

    fun retry(id: String): ProjectQueue? {
        val item = items.firstOrNull { it.id == id } ?: return null
        if (item.stage !in setOf(ProjectQueueStage.Failed, ProjectQueueStage.Interrupted) ||
            item.attempts >= PROJECT_QUEUE_ATTEMPTS) return null
        return copy(items = items.filterNot { it.id == id } + item.copy(
            stage = ProjectQueueStage.Queued, exitCode = null, owner = null,
        ))
    }

    fun remove(id: String): ProjectQueue? {
        val item = items.firstOrNull { it.id == id } ?: return null
        if (item.stage == ProjectQueueStage.Running) return null
        return copy(items = items.filterNot { it.id == id })
    }

    fun recover(owner: String): ProjectQueue = copy(items = items.map {
        if (it.stage == ProjectQueueStage.Running && it.owner != owner)
            it.copy(stage = ProjectQueueStage.Interrupted, owner = null)
        else it
    })

    private fun replace(item: ProjectQueueItem) = copy(items = items.map { if (it.id == item.id) item else it })

    fun encode(): String? {
        if (items.size > PROJECT_QUEUE_LIMIT || items.map { it.id }.toSet().size != items.size ||
            items.count { it.stage == ProjectQueueStage.Running } > 1 || items.any { !it.valid() }) return null
        val array = JSONArray()
        for (item in items) {
            array.put(JSONObject().put("id", item.id).put("project", item.project).put("task", item.task)
                .put("check", item.check.name).put("stage", item.stage.name).put("attempts", item.attempts)
                .put("exit", item.exitCode ?: JSONObject.NULL).put("owner", item.owner ?: JSONObject.NULL))
        }
        return JSONObject().put("version", 1).put("items", array).toString()
    }

    companion object {
        fun decode(raw: String): ProjectQueue? = runCatching {
            require(raw.length <= PROJECT_QUEUE_LIMIT * (MAX_AGENT_TASK * 6 + 2000))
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

    fun read(): ProjectQueue? = synchronized(lock) { runCatching { current() }.getOrNull() }

    fun change(transform: (ProjectQueue) -> ProjectQueue?): ProjectQueue? = synchronized(lock) {
        runCatching {
            val next = current()?.let(transform) ?: return@runCatching null
            val raw = next.encode() ?: return@runCatching null
            if (prefs.edit().putString("queue_v1", raw).commit()) next else null
        }.getOrNull()
    }

    fun claim(id: String): ProjectQueue? = change { it.claim(id, processOwner) }
    fun finish(item: ProjectQueueItem, exitCode: Int?, interrupted: Boolean): ProjectQueue? =
        change { it.finish(item.id, processOwner, item.attempts, exitCode, interrupted) }

    companion object {
        private val lock = Any()
        private val processOwner = UUID.randomUUID().toString()
    }
}
