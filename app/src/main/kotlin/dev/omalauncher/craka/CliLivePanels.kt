package dev.omalauncher.craka

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.R
import dev.omalauncher.net.openHttp
import dev.omalauncher.widgets.runtime.MediaListener
import kotlinx.coroutines.*
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale

@Composable
internal fun CliSparkline(points: List<Float>, modifier: Modifier, color: Color) {
    Canvas(modifier) {
        drawLine(color.copy(alpha = .22f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1.dp.toPx())
        if (points.size >= 2) {
            val max = 100f
            for (i in 1 until points.size) {
                val x0 = (i - 1) * size.width / (points.size - 1)
                val x1 = i * size.width / (points.size - 1)
                val y0 = size.height * (1f - points[i-1].coerceIn(0f, max) / max)
                val y1 = size.height * (1f - points[i].coerceIn(0f, max) / max)
                drawLine(color, Offset(x0, y0), Offset(x1, y1), 1.5.dp.toPx())
            }
        }
    }
}

private data class NetSample(val rx: Long, val tx: Long, val at: Long, val kind: String, val validated: Boolean)
private fun netSample(context: Context): NetSample {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val caps = manager.getNetworkCapabilities(manager.activeNetwork)
    val kind = when {
        caps == null -> "—"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        else -> "Network"
    }
    return NetSample(TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes(), SystemClock.elapsedRealtime(), kind,
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true)
}
internal fun cliBytesPerSecond(before: Long, after: Long, elapsedMs: Long): Long? =
    if (before < 0 || after < before || elapsedMs <= 0) null
    else ((after - before).toDouble() * 1000 / elapsedMs).takeIf { it.isFinite() && it <= Long.MAX_VALUE.toDouble() }?.toLong()

@Composable
internal fun CliNetworkPanel(resumed: Boolean) {
    val context = LocalContext.current
    var status by remember { mutableStateOf<NetSample?>(null) }
    var rates by remember { mutableStateOf<Pair<Long?, Long?>>(null to null) }
    LaunchedEffect(resumed) {
        if (!resumed) { status = null; rates = null to null; return@LaunchedEffect }
        var previous: NetSample? = null
        while (true) {
            val next = withContext(Dispatchers.IO) { runCatching { netSample(context) }.getOrNull() }
            rates = if (previous != null && next != null) {
                val old = previous
                cliBytesPerSecond(old.rx, next.rx, next.at - old.at) to cliBytesPerSecond(old.tx, next.tx, next.at - old.at)
            } else null to null
            previous = next; status = next
            delay(if (context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode) 10_000 else 3_000)
        }
    }
    CrakaText(":: net", color = CliCyan, mono = true, bold = true)
    CrakaText((status?.kind ?: "—") + " · " + stringResource(if (status?.validated == true) R.string.craka_live_validated else R.string.craka_live_unverified), mono = true, color = Muted)
    CrakaText("RX  " + (rates.first?.let { Formatter.formatShortFileSize(context, it) + "/s" } ?: "—"), color = CliAccent, mono = true)
    CrakaText("TX  " + (rates.second?.let { Formatter.formatShortFileSize(context, it) + "/s" } ?: "—"), color = CliCyan, mono = true)
    Action(stringResource(R.string.craka_network)) { CrakaActivity.open(context, CrakaActivity.NETWORK) }
    Action("Wi-Fi") { runCatching { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) } }
}

private data class InboxLine(val app: String, val at: Long)
private data class InboxRead(val available: Boolean, val lines: List<InboxLine>)

private fun readInbox(context: Context): InboxRead {
    val manager = context.getSystemService(NotificationManager::class.java)
    if (!manager.isNotificationListenerAccessGranted(ComponentName(context, MediaListener::class.java))) return InboxRead(false, emptyList())
    val listener = MediaListener.connected ?: return InboxRead(false, emptyList())
    val hidden = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY
    val rows = runCatching { listener.activeNotifications }.getOrNull() ?: return InboxRead(false, emptyList())
    return InboxRead(true, rows.filter { it.notification.flags and hidden == 0 }.sortedByDescending { it.postTime }.take(12).map { row ->
        val label = runCatching {
            val info = context.packageManager.getApplicationInfo(row.packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(row.packageName)
        InboxLine(label.filterNot(Char::isISOControl).take(100), row.postTime)
    })
}

@Composable
internal fun CliInboxPanel(resumed: Boolean) {
    val context = LocalContext.current
    val revision by MediaListener.changes.collectAsState()
    val result by produceState(InboxRead(false, emptyList()), resumed, revision) {
        value = if (resumed) withContext(Dispatchers.IO) { runCatching { readInbox(context) }.getOrDefault(InboxRead(false, emptyList())) } else InboxRead(false, emptyList())
    }
    CrakaText(":: inbox", color = CliCyan, mono = true, bold = true)
    CrakaText(stringResource(R.string.craka_live_inbox_note), color = Muted, size = 11, mono = true)
    if (!result.available) Action(stringResource(R.string.craka_live_inbox_access)) {
        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    } else {
        if (result.lines.isEmpty()) CrakaText(stringResource(R.string.craka_live_inbox_empty), color = Muted, mono = true)
        for (line in result.lines) Row(Modifier.fillMaxWidth().cliChrome(control = true).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrakaText(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(line.at)), color = CliCyan, mono = true, size = 12)
            CrakaText(line.app, Modifier.weight(1f), mono = true, maxLines = 2, size = 12)
        }
    }
}

private suspend fun boundedPublicGet(url: String, limit: Int): String = withContext(Dispatchers.IO) {
    val connection = openHttp(url, 8000, 8000)
    connection.instanceFollowRedirects = false
    connection.setRequestProperty("User-Agent", "CRAKA-OS-preview")
    try {
        if (connection.responseCode != 200) throw IOException("HTTP " + connection.responseCode)
        connection.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                if (output.size() + n > limit) throw IOException("Response too large")
                output.write(buffer, 0, n)
            }
            output.toByteArray().decodeToString()
        }
    } finally { connection.disconnect() }
}

internal fun validWeatherCity(city: String): Boolean =
    city.length in 2..80 && city.any(Char::isLetter) && city.all { it.isLetterOrDigit() || it in " -.,'()" }

@Composable
internal fun CliWeatherPanel() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("craka-cli-public", Context.MODE_PRIVATE) }
    var city by remember { mutableStateOf(prefs.getString("weather_city", "").orEmpty()) }
    var selected by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<String?>(null) }
    var checked by remember { mutableStateOf<Long?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val resumed = companionResumed()
    LaunchedEffect(selected, revision, resumed) {
        if (selected.isEmpty() || !resumed) { busy = false; return@LaunchedEffect }
        while (true) {
            busy = true; failed = false
            try {
                val value = boundedPublicGet("https://wttr.in/" + Uri.encode(selected) + "?format=%t%7C%C", 4096).trim()
                if (value.isBlank() || '|' !in value || value.length > 200) throw IOException("Invalid weather response")
                result = value.replace('|', ' ').filterNot(Char::isISOControl); checked = System.currentTimeMillis()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { busy = false }
            delay(30 * 60_000L)
        }
    }
    Column(Modifier.fillMaxWidth().cliChrome().padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CrakaText(":: weather", color = CliCyan, mono = true, bold = true)
        CrakaText(stringResource(R.string.craka_live_weather_note), color = Muted, mono = true, size = 11)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PublicInput(city, { city = it }, stringResource(R.string.craka_live_city), Modifier.weight(1f))
            Action(stringResource(R.string.craka_refresh), enabled = !busy && validWeatherCity(city.trim())) {
                val value = city.trim()
                if (selected != value) { result = null; checked = null }
                selected = value; revision++
                prefs.edit().putString("weather_city", value).apply()
            }
        }
        if (busy) CrakaText(stringResource(R.string.craka_wait), color = Muted)
        result?.let { CrakaText("$selected · $it", mono = true, color = CliAccent) }
        checked?.let { CrakaText(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(it)), mono = true, color = Muted, size = 11) }
        if (failed) CrakaText(stringResource(R.string.craka_live_fetch_failed), color = Pink, size = 11)
    }
}

internal fun validGithubLogin(login: String): Boolean =
    login.length in 1..39 && login.matches(Regex("[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*"))

private data class PublicRepo(val name: String, val updated: String)
private suspend fun publicRepos(login: String): List<PublicRepo> {
    require(validGithubLogin(login))
    val json = JSONArray(boundedPublicGet("https://api.github.com/users/" + login + "/repos?sort=updated&direction=desc&per_page=8", 524288))
    return (0 until minOf(json.length(), 8)).mapNotNull { i ->
        val entry = json.optJSONObject(i) ?: return@mapNotNull null
        val name = entry.optString("full_name").takeIf { it.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) } ?: return@mapNotNull null
        PublicRepo(name, entry.optString("updated_at").take(10))
    }
}

@Composable
internal fun CliGithubPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var login by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<PublicRepo>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    SurfaceCard(Modifier.fillMaxWidth()) {
        CrakaText("craka:~$ gh repo list", color = CliCyan, mono = true, bold = true, size = 12)
        CrakaText(stringResource(R.string.craka_live_github_note), color = Muted, size = 11, mono = true)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            PublicInput(login, { login = it }, "GitHub", Modifier.weight(1f))
            Action(stringResource(R.string.craka_refresh), enabled = !busy && validGithubLogin(login.trim())) {
                val requested = login.trim()
                busy = true; failed = false; rows = null
                scope.launch {
                    try { rows = publicRepos(requested) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { failed = true }
                    finally { busy = false }
                }
            }
        }
        if (busy) CrakaText(stringResource(R.string.craka_wait), color = Muted)
        if (failed) CrakaText(stringResource(R.string.craka_live_fetch_failed), color = Pink, size = 11)
        if (rows?.isEmpty() == true) CrakaText(stringResource(R.string.craka_live_repo_empty), color = Muted, size = 12)
        for (repo in rows.orEmpty()) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).cliChrome(control = true)
            .clickable { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/" + repo.name))) } }.padding(7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            CrakaText(repo.name, Modifier.weight(1f), color = CliAccent, mono = true, size = 12, maxLines = 2)
            CrakaText(repo.updated, mono = true, color = Muted, size = 11)
        }
    }
}

@Composable
private fun PublicInput(value: String, change: (String) -> Unit, placeholder: String, modifier: Modifier) {
    BasicTextField(value, { if (it.length <= 80 && it.none(Char::isISOControl)) change(it) },
        modifier.heightIn(min = 48.dp).cliChrome(control = true).padding(horizontal = 8.dp),
        singleLine = true, textStyle = TextStyle(color = Ink, fontFamily = FontFamily.Monospace, fontSize = 13.sp),
        cursorBrush = SolidColor(CliAccent),
        decorationBox = { field -> Box(contentAlignment = Alignment.CenterStart) {
            if (value.isBlank()) CrakaText(placeholder, mono = true, color = Muted, size = 12)
            field()
        } })
}
