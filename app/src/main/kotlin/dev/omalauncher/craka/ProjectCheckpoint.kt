package dev.omalauncher.craka

import android.content.Context
import org.json.JSONObject

internal enum class ProjectCheckpointStage { Running, Finished, Interrupted, Failed, RepairRequested }

internal data class ProjectCheckpoint(
    val project: String,
    val task: String,
    val check: ProjectCheck,
    val stage: ProjectCheckpointStage,
    val exitCode: Int? = null,
) {
    fun requestRepair(): ProjectCheckpoint? =
        if (stage == ProjectCheckpointStage.Finished && exitCode != null && exitCode != 0 && task.isNotBlank())
            copy(stage = ProjectCheckpointStage.RepairRequested).takeIf { it.encode() != null }
        else null

    fun encode(): String? {
        if (!validProjectName(project) || task.length > MAX_AGENT_TASK ||
            looksLikeSecret(project) || looksLikeSecret(task) ||
            (stage !in setOf(ProjectCheckpointStage.Finished, ProjectCheckpointStage.RepairRequested) && exitCode != null) ||
            (stage == ProjectCheckpointStage.RepairRequested && (exitCode == null || exitCode == 0 || task.isBlank()))
        ) return null
        return JSONObject().put("version", 1).put("project", project).put("task", task)
            .put("check", check.name).put("stage", stage.name)
            .put("exit", exitCode ?: JSONObject.NULL).toString()
    }

    companion object {
        fun decode(raw: String): ProjectCheckpoint? = runCatching {
            require(raw.length <= MAX_AGENT_TASK * 6 + 2000)
            val json = JSONObject(raw)
            require(json.getInt("version") == 1)
            val value = ProjectCheckpoint(
                json.getString("project"), json.getString("task"),
                ProjectCheck.valueOf(json.getString("check")),
                ProjectCheckpointStage.valueOf(json.getString("stage")),
                if (json.isNull("exit")) null else json.getInt("exit"),
            )
            require(value.encode() != null)
            if (value.stage == ProjectCheckpointStage.Running)
                value.copy(stage = ProjectCheckpointStage.Interrupted)
            else value
        }.getOrNull()
    }
}

internal class ProjectCheckpointStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("craka-project-checkpoint", Context.MODE_PRIVATE)

    fun read(): ProjectCheckpoint? = runCatching {
        prefs.getString("latest", null)?.let { ProjectCheckpoint.decode(it) }
    }.getOrNull()

    fun write(value: ProjectCheckpoint): Boolean = runCatching {
        val raw = value.encode() ?: return false
        prefs.edit().putString("latest", raw).commit()
    }.getOrDefault(false)

    fun clear(): Boolean = runCatching {
        prefs.edit().remove("latest").commit()
    }.getOrDefault(false)
}
