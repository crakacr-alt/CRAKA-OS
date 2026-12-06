package dev.omalauncher.craka

import dev.omalauncher.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal enum class SystemProposal(val wire: String, val label: Int) {
    Files("open_files", dev.omalauncher.R.string.craka_files),
    Terminal("open_terminal", dev.omalauncher.R.string.craka_terminal),
    Workspace("open_workspace", dev.omalauncher.R.string.craka_workspace),
    Glass("open_glass_settings", dev.omalauncher.R.string.craka_aura),
    Settings("open_android_settings", R.string.craka_owl_settings),
    Linux("open_linux", R.string.craka_linux),
    Device("read_device_status", R.string.assistant_plan_device),
    Wifi("open_wifi_settings", R.string.assistant_plan_wifi),
    Dim("dim_screen", R.string.assistant_plan_dim),
    Brighten("brighten_screen", R.string.assistant_plan_brighten),
    Halve("halve_brightness", R.string.assistant_plan_halve),
}

internal fun parseSystemProposal(text: String): SystemProposal? {
    val json = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    if (json.length !in 1..180) return null
    return runCatching {
        val tokener = JSONTokener(json)
        val payload = tokener.nextValue() as JSONObject
        if (tokener.nextClean() != 0.toChar() || payload.keys().asSequence().toSet() != setOf("action")) return null
        SystemProposal.entries.singleOrNull { it.wire == payload.optString("action") }
    }.getOrNull()
}

internal fun SystemProposal.command(): AssistantCommand = when (this) {
    SystemProposal.Files -> AssistantCommand.Page.Files
    SystemProposal.Terminal -> AssistantCommand.Page.Terminal
    SystemProposal.Workspace -> AssistantCommand.Page.Workspace
    SystemProposal.Glass -> AssistantCommand.Page.Aura
    SystemProposal.Settings -> AssistantCommand.Page.Settings
    SystemProposal.Linux -> AssistantCommand.Page.LinuxWorkspace
    SystemProposal.Device -> AssistantCommand.Page.System
    SystemProposal.Wifi -> AssistantCommand.Page.Wifi
    SystemProposal.Dim -> AssistantCommand.AdjustBrightness.Dim
    SystemProposal.Brighten -> AssistantCommand.AdjustBrightness.Brighten
    SystemProposal.Halve -> AssistantCommand.AdjustBrightness.Halve
}

private const val MAX_SYSTEM_STEPS = 4

internal val systemPlanSpec = JSONObject()
    .put("type", "object").put("additionalProperties", false).put("required", JSONArray(listOf("actions")))
    .put("properties", JSONObject().put("actions", JSONObject().put("type", "array")
        .put("maxItems", MAX_SYSTEM_STEPS)
        .put("items", JSONObject().put("type", "string").put("enum", JSONArray(SystemProposal.entries.map { it.wire })))))

internal fun parseSystemPlan(text: String): List<SystemProposal>? {
    val json = text.trim()
    if (json.length !in 1..512) return null
    return runCatching {
        val tokenizer = JSONTokener(json)
        val payload = tokenizer.nextValue() as JSONObject
        require(tokenizer.nextClean() == 0.toChar() && payload.length() == 1)
        val items = payload.getJSONArray("actions")
        require(items.length() in 1..MAX_SYSTEM_STEPS)
        val actions = List(items.length()) { index ->
            val wire = items.get(index) as String
            SystemProposal.entries.single { it.wire == wire }
        }
        require(actions.distinct() == actions)
        actions
    }.getOrNull()
}

internal data class AssistantActionResult(val message: String, val completed: Boolean)

internal enum class SystemPlanStepStatus(val label: Int) {
    Completed(R.string.assistant_plan_status_completed),
    Failed(R.string.assistant_plan_status_failed),
    Cancelled(R.string.assistant_plan_status_cancelled),
    Skipped(R.string.assistant_plan_status_skipped),
}

internal data class SystemPlanStepReport(
    val step: SystemProposal,
    val status: SystemPlanStepStatus,
    val message: String? = null,
)

internal suspend fun runSystemPlan(
    steps: List<SystemProposal>,
    execute: suspend (AssistantCommand) -> AssistantActionResult,
    observe: (List<SystemPlanStepReport>) -> Unit,
): List<SystemPlanStepReport> {
    require(steps.size in 1..MAX_SYSTEM_STEPS && steps.distinct() == steps)
    val report = mutableListOf<SystemPlanStepReport>()
    var currentIndex = 0
    try {
        for ((index, step) in steps.withIndex()) {
            currentIndex = index
            currentCoroutineContext().ensureActive()
            val result = execute(step.command())
            report += SystemPlanStepReport(
                step,
                if (result.completed) SystemPlanStepStatus.Completed else SystemPlanStepStatus.Failed,
                result.message,
            )
            if (!result.completed) {
                report += steps.drop(index + 1).map { SystemPlanStepReport(it, SystemPlanStepStatus.Skipped) }
                break
            }
        }
    } catch (cancelled: CancellationException) {
        if (report.size == currentIndex) {
            report += SystemPlanStepReport(steps[currentIndex], SystemPlanStepStatus.Cancelled)
        }
        report += steps.drop(report.size).map { SystemPlanStepReport(it, SystemPlanStepStatus.Skipped) }
        observe(report.toList())
        throw cancelled
    } catch (failure: Exception) {
        if (report.size == currentIndex) {
            report += SystemPlanStepReport(steps[currentIndex], SystemPlanStepStatus.Failed, failure.message)
        }
        report += steps.drop(report.size).map { SystemPlanStepReport(it, SystemPlanStepStatus.Skipped) }
        observe(report.toList())
        throw failure
    }
    return report.toList().also(observe)
}

private val planVerb = Regex("^(?:открой|покажи|включи|переключись|сделай|убавь|снизь|уменьши|увеличь|прибавь|open|show|switch|make|dim|brighten|lower|raise|halve)(?![\\p{L}\\p{N}_])")
private val planTopic = Regex("(?<![\\p{L}\\p{N}_])(linux|линукс|яркост\\p{L}*|подсветк\\p{L}*|brightness|dim|brighten|wi-fi|wifi)(?![\\p{L}\\p{N}_])")

internal fun systemPlanRequest(text: String): Boolean {
    val normalized = normalizeAssistantText(text)
    return normalized in setOf("слишком ярко", "сделай экран немного темнее", "screen is too bright") ||
        (planVerb.containsMatchIn(normalized) && planTopic.containsMatchIn(normalized))
}

private val planConjunction = Regex(" +(?:и|and) +")
private val relativeBrightness = mapOf(
    "слишком ярко" to SystemProposal.Dim,
    "сделай экран немного темнее" to SystemProposal.Dim,
    "убавь подсветку" to SystemProposal.Dim,
    "dim the screen a bit" to SystemProposal.Dim,
    "screen is too bright" to SystemProposal.Dim,
    "make the screen a bit brighter" to SystemProposal.Brighten,
    "уменьши яркость примерно вдвое" to SystemProposal.Halve,
    "halve the brightness" to SystemProposal.Halve,
)

internal fun fastSystemPlan(text: String): List<SystemProposal>? {
    if (text.any(Char::isISOControl)) return null
    val normalized = normalizeAssistantText(text)
    val chunks = normalized.split(planConjunction, limit = MAX_SYSTEM_STEPS + 1)
    if (chunks.size > MAX_SYSTEM_STEPS) return null
    val steps = chunks.map { chunk ->
        relativeBrightness[chunk]?.let { return@map it }
        val command = fastAssistantCommand(chunk) ?: return null
        SystemProposal.entries.firstOrNull { it.command() == command }
        ?: return null
    }
    return steps.takeIf { it.distinct() == it }
}
