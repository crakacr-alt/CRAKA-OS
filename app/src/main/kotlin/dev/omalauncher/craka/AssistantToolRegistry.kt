package dev.omalauncher.craka

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal enum class SystemProposal(val wire: String, val label: Int) {
    Files("open_files", dev.omalauncher.R.string.craka_files),
    Terminal("open_terminal", dev.omalauncher.R.string.craka_terminal),
    Workspace("open_workspace", dev.omalauncher.R.string.craka_workspace),
    Glass("open_glass_settings", dev.omalauncher.R.string.craka_aura),
    Settings("open_android_settings", dev.omalauncher.R.string.craka_owl_settings),
}

internal val systemToolSpec = JSONObject()
    .put("type", "object").put("additionalProperties", false).put("required", JSONArray(listOf("action")))
    .put("properties", JSONObject().put("action", JSONObject().put("enum", JSONArray(SystemProposal.entries.map { it.wire } + "none"))))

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
}
