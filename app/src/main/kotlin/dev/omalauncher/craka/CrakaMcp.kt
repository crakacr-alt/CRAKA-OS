package dev.omalauncher.craka

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

internal const val MAX_CRAKA_MCP = 8

internal data class CrakaMcpRemote(val name: String, val url: String) {
    init {
        require(name.matches(Regex("mcp_[a-z][a-z0-9]{0,23}")))
        val uri = URI(url)
        require(url.length <= 2048 && uri.scheme == "https" && uri.host != null &&
            uri.userInfo == null && uri.query == null && uri.fragment == null && !looksLikeSecret(url))
    }
    fun config() = JSONObject().put("type", "remote").put("url", url).put("codemode", false)
    fun json() = JSONObject().put("name", name).put("url", url)
}

internal fun parseCrakaMcpRemote(name: String, url: String): CrakaMcpRemote? = runCatching {
    CrakaMcpRemote("mcp_" + name.trim(), url.trim())
}.getOrNull()

internal class CrakaMcpStore(context: Context) {
    private val prefs = context.getSharedPreferences("craka-mcp", Context.MODE_PRIVATE)
    fun read(): List<CrakaMcpRemote> = runCatching {
        val data = JSONArray(prefs.getString("remotes", "[]"))
        List(data.length().coerceAtMost(MAX_CRAKA_MCP)) { index ->
            val entry = data.getJSONObject(index)
            CrakaMcpRemote(entry.getString("name"), entry.getString("url"))
        }.distinctBy { it.name }
    }.getOrDefault(emptyList())
    fun save(items: List<CrakaMcpRemote>) {
        require(items.size <= MAX_CRAKA_MCP && items.distinctBy { it.name }.size == items.size)
        prefs.edit().putString("remotes", JSONArray(items.map { it.json() }).toString()).apply()
    }
}

@Composable
internal fun CrakaMcpDialog(canRun: Boolean, close: () -> Unit, run: (List<CrakaMcpRemote>) -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { CrakaMcpStore(context) }
    var items by remember { mutableStateOf(store.read()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    val candidate = parseCrakaMcpRemote(name, url)
    Dialog(onDismissRequest = close) {
        SurfaceCard(Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState())) {
            CrakaText(stringResource(R.string.craka_mcp_manage), bold = true, mono = true)
            CrakaText(stringResource(R.string.craka_mcp_notice), color = Muted, size = 12)
            for (item in items) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Action(item.name + if (item.name in selected) " [x]" else " [ ]", Modifier.weight(1f), highlight = item.name in selected) {
                        selected = if (item.name in selected) selected - item.name else selected + item.name
                    }
                    Action(stringResource(R.string.craka_mcp_remove)) {
                        items = items.filterNot { it.name == item.name }
                        selected = selected - item.name
                        store.save(items)
                    }
                }
                CrakaText(item.url, size = 11, color = Muted, mono = true)
            }
            Field(name, { name = it.take(24) }, stringResource(R.string.craka_mcp_name), Modifier.fillMaxWidth())
            Field(url, { url = it.take(2048) }, stringResource(R.string.craka_mcp_url), Modifier.fillMaxWidth())
            Action(stringResource(R.string.craka_mcp_add), enabled = candidate != null && items.size < MAX_CRAKA_MCP && items.none { it.name == candidate.name }) {
                candidate?.let {
                    items = items + it
                    store.save(items)
                    name = ""
                    url = ""
                }
            }
            Action(stringResource(R.string.craka_mcp_launch), enabled = canRun && selected.isNotEmpty(), highlight = true) {
                run(items.filter { it.name in selected })
            }
            Action(stringResource(R.string.craka_close), onClick = close)
        }
    }
}
