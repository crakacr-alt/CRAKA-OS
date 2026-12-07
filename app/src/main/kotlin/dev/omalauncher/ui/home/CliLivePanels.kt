package dev.omalauncher.ui.home

import android.app.Notification
import android.content.Intent
import android.net.TrafficStats
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.R
import dev.omalauncher.craka.*
import dev.omalauncher.widgets.runtime.MediaListener
import kotlinx.coroutines.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

internal fun cliBytesPerSecond(before: Long, after: Long, elapsed: Long): Long? =
    if (before < 0 || after < before || elapsed <= 0) null else ((after - before).toDouble() * 1000 / elapsed).toLong()

@Composable
internal fun CliNetworkPanel(resumed: Boolean) {
    val context = LocalContext.current
    var rx by remember { mutableStateOf<Long?>(null) }
    var tx by remember { mutableStateOf<Long?>(null) }
    var totalRx by remember { mutableStateOf(-1L) }
    var totalTx by remember { mutableStateOf(-1L) }
    LaunchedEffect(resumed) {
        if (!resumed) return@LaunchedEffect
        var lastRx = TrafficStats.getTotalRxBytes()
        var lastTx = TrafficStats.getTotalTxBytes()
        var last = SystemClock.elapsedRealtime()
        while (true) {
            delay(2_000)
            val now = SystemClock.elapsedRealtime()
            totalRx = TrafficStats.getTotalRxBytes()
            totalTx = TrafficStats.getTotalTxBytes()
            rx = cliBytesPerSecond(lastRx, totalRx, now - last)
            tx = cliBytesPerSecond(lastTx, totalTx, now - last)
            lastRx = totalRx; lastTx = totalTx; last = now
        }
    }
    fun rate(value: Long?) = value?.let { Formatter.formatShortFileSize(context, it) + "/s" } ?: "—"
    fun total(value: Long) = if (value >= 0) Formatter.formatShortFileSize(context, value) else "—"
    CrakaText(":: network · device totals", color = CliCyan, mono = true, bold = true)
    CrakaText("RX  ${rate(rx)}  /  ${total(totalRx)}", mono = true)
    CrakaText("TX  ${rate(tx)}  /  ${total(totalTx)}", mono = true)
    Action("network tools", Modifier.fillMaxWidth()) { CrakaActivity.open(context, CrakaActivity.NETWORK) }
    Action("wifi", Modifier.fillMaxWidth()) { runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
}

@Composable
internal fun CliIncomingPanel(resumed: Boolean) {
    val context = LocalContext.current
    val changes by MediaListener.changes.collectAsState()
    val events by produceState<List<Pair<String, Long>>?>(null, resumed, changes) {
        value = if (!resumed) null else withContext(Dispatchers.IO) {
            val listener = MediaListener.connected ?: return@withContext null
            runCatching {
                listener.activeNotifications.orEmpty().filter {
                    it.notification.visibility != Notification.VISIBILITY_SECRET &&
                        it.notification.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY) == 0
                }.sortedByDescending { it.postTime }.take(12).map { it.packageName to it.postTime }
            }.getOrNull()
        }
    }
    CrakaText(":: incoming", color = CliCyan, mono = true, bold = true)
    if (events == null) {
        CrakaText(stringResource(R.string.craka_cli_inbox_access), color = Muted, size = 12)
        Action(stringResource(R.string.craka_cli_inbox_settings)) {
            runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
    } else {
        if (events.orEmpty().isEmpty()) CrakaText(stringResource(R.string.craka_cli_inbox_empty), color = Muted, size = 12)
        for ((app, timestamp) in events.orEmpty()) {
            Row(Modifier.fillMaxWidth().cliChrome(control = true).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                CrakaText(app, Modifier.weight(1f), mono = true, size = 12, maxLines = 2)
                CrakaText(android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(timestamp)), color = CliCyan, mono = true, size = 12)
            }
        }
    }
}

private data class CliWeather(val temperature: String, val condition: String, val feels: String, val humidity: String)

private suspend fun fetchCliWeather(city: String): CliWeather = withContext(Dispatchers.IO) {
    val encoded = URLEncoder.encode(city, "UTF-8").replace("+", "%20")
    val connection = URL("https://wttr.in/$encoded?format=j1").openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        if (connection.responseCode != 200) error("Weather unavailable")
        val data = connection.inputStream.bufferedReader().use { reader ->
            val buffer = CharArray(2048)
            val out = StringBuilder()
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                if (out.length + count > 196608) error("Weather response too large")
                out.append(buffer, 0, count)
            }
            JSONObject(out.toString())
        }.getJSONArray("current_condition").getJSONObject(0)
        CliWeather(data.getString("temp_C"), data.getJSONArray("weatherDesc").getJSONObject(0).getString("value").take(80),
            data.getString("FeelsLikeC"), data.getString("humidity"))
    } finally { connection.disconnect() }
}

@Composable
internal fun CliWeatherPanel(resumed: Boolean) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("craka-cli-weather", android.content.Context.MODE_PRIVATE) }
    var city by rememberSaveable { mutableStateOf(prefs.getString("city", "").orEmpty()) }
    var requestedCity by remember { mutableStateOf(prefs.getString("city", "").orEmpty()) }
    var revision by remember { mutableIntStateOf(0) }
    var data by remember { mutableStateOf<CliWeather?>(null) }
    var error by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(requestedCity, revision, resumed) {
        if (!resumed || requestedCity.isBlank()) return@LaunchedEffect
        while (true) {
            loading = true
            try { data = fetchCliWeather(requestedCity); error = false }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = true; data = null }
            finally { loading = false }
            delay(30 * 60_000L)
        }
    }
    Column(Modifier.fillMaxWidth().cliChrome().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        CrakaText(stringResource(R.string.craka_cli_weather), color = CliCyan, mono = true, bold = true, size = 12)
        data?.let {
            CrakaText("$requestedCity · ${it.temperature}°C", color = CliAccent, mono = true, size = 16, bold = true)
            CrakaText("${it.condition} · feels ${it.feels}°C · RH ${it.humidity}%", color = Muted, mono = true, size = 11)
        }
        if (error) CrakaText(stringResource(R.string.craka_cli_weather_error), color = Muted, size = 12)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicTextField(city, { city = it.take(80).filterNot(Char::isISOControl) }, Modifier.weight(1f).cliChrome(control = true).padding(10.dp),
                singleLine = true, textStyle = TextStyle(color = Ink, fontSize = 13.sp, fontFamily = FontFamily.Monospace), cursorBrush = SolidColor(CliAccent),
                decorationBox = { field -> Box { if (city.isBlank()) CrakaText(stringResource(R.string.craka_cli_weather_city), color = Muted, size = 12); field() } })
            Action(if (loading) "..." else "refresh", enabled = !loading && city.isNotBlank()) {
                requestedCity = city.trim()
                prefs.edit().putString("city", requestedCity).apply()
                data = null; revision++
            }
        }
        if (requestedCity.isNotBlank()) Action(stringResource(R.string.craka_cli_weather_disable), Modifier.fillMaxWidth()) {
            requestedCity = ""; city = ""; data = null; error = false; loading = false
            prefs.edit().remove("city").apply()
        }
        CrakaText(stringResource(R.string.craka_cli_weather_privacy), color = Muted, size = 10)
    }
}
