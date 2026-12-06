package dev.omalauncher.craka

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal enum class VerificationStage { Running, Paused, Complete }

internal data class VerificationOutcome(val check: ProjectCheck, val exitCode: Int?)

internal data class ProjectVerification(
    val project: String,
    val task: String,
    val checks: List<ProjectCheck>,
    val outcomes: List<VerificationOutcome> = emptyList(),
    val stage: VerificationStage = VerificationStage.Paused,
) {
    fun encode(): String? {
        if (!validProjectName(project) || task.length > MAX_AGENT_TASK ||
            looksLikeSecret(project) || looksLikeSecret(task) ||
            checks.isEmpty() || checks.size > ProjectCheck.entries.size || checks.distinct() != checks ||
            outcomes.map { it.check } != checks.take(outcomes.size) ||
            (stage == VerificationStage.Complete && outcomes.size != checks.size)
        ) return null
        return JSONObject().put("version", 1).put("project", project).put("task", task)
            .put("stage", stage.name).put("checks", JSONArray(checks.map { it.name }))
            .put("outcomes", JSONArray(outcomes.map { it.exitCode ?: JSONObject.NULL })).toString()
    }

    companion object {
        fun decode(raw: String): ProjectVerification? = runCatching {
            require(raw.length <= MAX_AGENT_TASK * 6 + 2000)
            val json = JSONObject(raw)
            require(json.getInt("version") == 1)
            val names = json.getJSONArray("checks")
            require(names.length() in 1..ProjectCheck.entries.size)
            val checks = List(names.length()) { ProjectCheck.valueOf(names.getString(it)) }
            val exits = json.getJSONArray("outcomes")
            require(exits.length() <= checks.size)
            val outcomes = List(exits.length()) {
                VerificationOutcome(checks[it], if (exits.isNull(it)) null else exits.getInt(it))
            }
            val stage = VerificationStage.valueOf(json.getString("stage"))
            ProjectVerification(json.getString("project"), json.getString("task"), checks, outcomes,
                if (stage == VerificationStage.Running) VerificationStage.Paused else stage).also {
                require(it.encode() != null)
            }
        }.getOrNull()
    }
}

internal val projectVerificationLock = Mutex()

internal fun projectVerificationPlan(check: ProjectCheck, gitProject: Boolean) =
    if (check == ProjectCheck.Python && gitProject) listOf(ProjectCheck.GitDiff, ProjectCheck.Python) else listOf(check)

internal class VerificationWriteFailed : IllegalStateException()

internal suspend fun runProjectVerification(
    start: ProjectVerification,
    save: suspend (ProjectVerification) -> Boolean,
    execute: suspend (ProjectCheck) -> ProjectCheckResult,
    onResult: (ProjectCheckResult) -> Unit = {},
): ProjectVerification {
    require(start.stage == VerificationStage.Paused && start.encode() != null)
    var checkpoint = start.copy(stage = VerificationStage.Running)
    if (!save(checkpoint)) throw VerificationWriteFailed()
    var finished = false
    try {
        for (check in start.checks.drop(start.outcomes.size)) {
            val result = execute(check)
            check(result.check == check)
            val updated = checkpoint.copy(outcomes = checkpoint.outcomes + VerificationOutcome(check, result.exitCode))
            withContext(NonCancellable) {
                if (!save(updated)) throw VerificationWriteFailed()
                checkpoint = updated
            }
            onResult(result)
        }
        val completed = checkpoint.copy(stage = VerificationStage.Complete)
        if (!save(completed)) throw VerificationWriteFailed()
        finished = true
        return completed
    } finally {
        if (!finished) withContext(NonCancellable) {
            save(checkpoint.copy(stage = VerificationStage.Paused))
        }
    }
}
