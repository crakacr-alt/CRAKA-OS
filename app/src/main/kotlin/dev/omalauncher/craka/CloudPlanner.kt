package dev.omalauncher.craka

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal const val DEFAULT_CLOUD_MODEL = "gpt-5-mini"
internal data class CloudPlannerSettings(val key: String, val model: String) {
    val valid get() = key.isNotBlank() && key.length <= 256 && key.none { it.isWhitespace() || it.isISOControl() } &&
        model.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,80}"))
}

internal fun readCloudPlanner(context: Context): CloudPlannerSettings? =
    Vault(context).read("openai-planner")?.let {
        CloudPlannerSettings(it.optString("key"), it.optString("model", DEFAULT_CLOUD_MODEL)).takeIf(CloudPlannerSettings::valid)
    }

internal fun saveCloudPlanner(context: Context, settings: CloudPlannerSettings) {
    if (settings.key.isBlank()) {
        Vault(context).delete("openai-planner")
    } else {
        require(settings.valid)
        Vault(context).write("openai-planner", JSONObject().put("key", settings.key).put("model", settings.model))
    }
}

internal fun cloudProjectPlan(settings: CloudPlannerSettings, task: String, instructions: String = "Draft a concrete implementation plan for a local coding assistant. Keep it self-contained and use the user's language. Include scope, small implementation steps and acceptance checks. Stay within ordinary software development. Do not fetch resources or request credentials.", maxOutputTokens: Int = 2500): String {
    require(settings.valid && task.isNotBlank() && task.length <= MAX_AGENT_TASK)
    val connection = URI("https://api.openai.com/v1/responses").toURL().openConnection() as HttpsURLConnection
    try {
        connection.requestMethod = "POST"
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        connection.connectTimeout = 12_000
        connection.readTimeout = 110_000
        connection.setRequestProperty("Authorization", "Bearer " + settings.key)
        connection.setRequestProperty("Content-Type", "application/json")
        val response = JSONObject().put("model", settings.model).put("input", task).put("store", false)
            .put("instructions", instructions)
            .put("max_output_tokens", maxOutputTokens.coerceIn(128, 2500)).toString().encodeToByteArray()
        connection.setFixedLengthStreamingMode(response.size)
        connection.outputStream.use { it.write(response) }
        val status = connection.responseCode
        if (status !in 200..299) throw IOException("OpenAI API: HTTP " + status)
        val data = connection.inputStream.use { it.readBoundedBytes(1024 * 1024) }
        return responsePlanText(JSONObject(data.decodeToString()))
    } finally {
        connection.disconnect()
    }
}

internal fun responsePlanText(response: JSONObject): String {
    val output = response.getJSONArray("output")
    val text = buildList {
        for (i in 0 until output.length()) {
            val item = output.getJSONObject(i)
            if (item.optString("type") != "message") continue
            val content = item.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                val part = content.getJSONObject(j)
                if (part.optString("type") == "output_text") add(part.optString("text"))
            }
        }
    }.joinToString("\n").trim().take(MAX_AGENT_TASK)
    if (response.optString("status") != "completed" || text.isBlank()) throw IOException("OpenAI API did not return a finished plan.")
    return text
}
