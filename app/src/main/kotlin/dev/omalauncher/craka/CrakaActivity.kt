package dev.omalauncher.craka

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.StatFs
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.Formatter
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.App
import dev.omalauncher.BuildConfig
import dev.omalauncher.MainActivity
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.URI
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection

class CrakaActivity : ComponentActivity() {
    private val runtime get() = (application as App).runtime
    private val tool get() = intent.getStringExtra(EXTRA_TOOL) ?: SETTINGS

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.rgb(11, 15, 25)
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.rgb(11, 15, 25)
        runtime.start()
        val store = ProfileStore.get(this)
        val title = when (tool) {
            SYSTEM -> R.string.craka_system_title
            MONITOR -> R.string.craka_monitor_title
            SERVERS -> R.string.craka_servers
            SSH -> R.string.craka_ssh
            FILES -> R.string.craka_sftp
            AI -> R.string.craka_ai
            SETUP -> R.string.craka_setup
            NETWORK -> R.string.craka_network
            AURA -> R.string.craka_aura
            GIT -> R.string.craka_git
            PACK -> R.string.craka_pack
            INFRA -> R.string.craka_auto_infra
            else -> R.string.craka_settings
        }
        val cli = tool in setOf(SERVERS, SSH, FILES, NETWORK, GIT, INFRA, MONITOR, SYSTEM)
        setContent {
            CompositionLocalProvider(LocalCrakaCli provides cli) {
            CliGlassHost(runtime, cli) {
            Column(
                Modifier.fillMaxSize().then(if (cli) Modifier else Modifier.background(Backdrop)).safeDrawingPadding().imePadding().padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action(stringResource(R.string.craka_close)) { onBackPressedDispatcher.onBackPressed() }
                    CrakaText(if (cli) ":: " + stringResource(title) else stringResource(title), Modifier.weight(1f), size = if (cli) 16 else 22, bold = true, maxLines = 1, color = if (cli) CliCyan else Ink)
                }
                when (tool) {
                    SYSTEM -> SenkoSystemScreen(runtime)
                    MONITOR -> ServerMonitorScreen(store) { open(this@CrakaActivity, SERVERS) }
                    SERVERS -> ProfileScreen(store) { open(this@CrakaActivity, it) }
                    SSH -> RemoteShellScreen(runtime, store) { open(this@CrakaActivity, SERVERS); finish() }
                    FILES -> SftpScreen(store) { open(this@CrakaActivity, SERVERS); finish() }
                    AI -> AiScreen(runtime, intent.getStringExtra(EXTRA_MESSAGE).orEmpty(), intent.getBooleanExtra(EXTRA_REVIEW, false))
                    SETUP -> AssistantSetup(runtime)
                    NETWORK -> NetworkScreen()
                    AURA -> AuraStudio(runtime)
                    GIT -> GitWorkspace(runtime)
                    PACK -> WorkspacePackScreen(runtime, intent.getStringExtra(EXTRA_MESSAGE).orEmpty())
                    INFRA -> InfrastructureBoard(runtime, store)
                    else -> WorkspaceSettings(runtime)
                }
            }
            }
            }
        }
    }

    override fun onPause() {
        if (tool == SSH) {
            runtime.keyboard.flush()
            runtime.keyboard.target = null
        }
        super.onPause()
    }

    @Suppress("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (tool == SSH && runtime.keyboard.target != null && runtime.keyboard.handle(event)) || super.dispatchKeyEvent(event)

    companion object {
        internal const val SYSTEM = "system_readiness"
        internal const val MONITOR = "server_monitor"
        internal const val SERVERS = "servers"
        internal const val SSH = "ssh"
        internal const val FILES = "sftp"
        internal const val AI = "ai"
        internal const val SETUP = "setup"
        internal const val NETWORK = "network"
        internal const val AURA = "aura"
        internal const val GIT = "git"
        internal const val PACK = "workspace_pack"
        internal const val INFRA = "infrastructure"
        internal const val SETTINGS = "settings"
        private const val EXTRA_TOOL = "craka.tool"
        private const val EXTRA_MESSAGE = "craka.message"
        private const val EXTRA_REVIEW = "craka.review"

        internal fun open(context: Context, tool: String, prompt: String? = null, reviewTask: Boolean = false) {
            context.startActivity(Intent(context, CrakaActivity::class.java).putExtra(EXTRA_TOOL, tool).putExtra(EXTRA_MESSAGE, prompt).putExtra(EXTRA_REVIEW, reviewTask))
        }
    }
}

@Composable
private fun WorkspaceSettings(runtime: Runtime) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val summary = remember {
        val ram = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(ram)
        resources.getString(
            R.string.craka_device_info,
            Build.MODEL, Build.VERSION.RELEASE,
            Formatter.formatFileSize(context, StatFs(context.filesDir.path).availableBytes),
            Formatter.formatFileSize(context, ram.availMem),
        )
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(stringResource(R.string.craka_test_info), bold = true, color = Mint)
            CrakaText(summary, color = Muted)
        }
        Action(stringResource(R.string.craka_system_title), Modifier.fillMaxWidth()) { CrakaActivity.open(context, CrakaActivity.SYSTEM) }
        Action(stringResource(R.string.craka_pack), Modifier.fillMaxWidth(), highlight = true) { CrakaActivity.open(context, CrakaActivity.PACK) }
        Action(stringResource(R.string.craka_aura), Modifier.fillMaxWidth()) { CrakaActivity.open(context, CrakaActivity.AURA) }
        Action(stringResource(R.string.craka_add_tile), Modifier.fillMaxWidth()) { addCrakaTile(context) }
        Action(stringResource(R.string.craka_home_settings), Modifier.fillMaxWidth()) { showHomeSettings(context) }
        Action(stringResource(R.string.craka_owl_settings), Modifier.fillMaxWidth()) { runtime.openSettings() }
        Action(stringResource(R.string.craka_setup_install), Modifier.fillMaxWidth()) { CrakaActivity.open(context, CrakaActivity.SETUP) }
        Action(stringResource(R.string.craka_linux_setup), Modifier.fillMaxWidth()) { runtime.openSettings(SettingsPage.Linux) }
        Action(stringResource(R.string.craka_servers), Modifier.fillMaxWidth()) { CrakaActivity.open(context, CrakaActivity.SERVERS) }
        Action(stringResource(R.string.craka_auto_infra), Modifier.fillMaxWidth()) { CrakaActivity.open(context, CrakaActivity.INFRA) }
        if (BuildConfig.APPLICATION_ID == "io.craka.os.community") CommunityUpdateCard(runtime)
        Action(stringResource(R.string.assistant_safe_mode), Modifier.fillMaxWidth()) { LauncherRecovery.open(context) }
        Action(stringResource(R.string.assistant_title), Modifier.fillMaxWidth()) { context.startActivity(Intent(context, AssistantActivity::class.java)) }
    }
}

@Composable
private fun NetworkScreen() {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(stringResource(R.string.craka_audit), color = Blue, bold = true)
            LabeledField(R.string.craka_url, url) { url = it }
            Action(stringResource(R.string.craka_ask_network), highlight = true, enabled = !busy) {
                val parsed = runCatching { URI(url.trim()) }.getOrNull()
                if (parsed?.scheme != "https" || parsed.host == null || parsed.userInfo != null) {
                    result = resources.getString(R.string.craka_invalid_url)
                    return@Action
                }
                busy = true
                result = null
                scope.launch {
                    try {
                        result = withContext(Dispatchers.IO) {
                            val start = System.nanoTime()
                            val connection = parsed.toURL().openConnection() as HttpsURLConnection
                            try {
                                connection.requestMethod = "HEAD"
                                connection.connectTimeout = 8000
                                connection.readTimeout = 8000
                                connection.instanceFollowRedirects = false
                                val status = connection.responseCode
                                val duration = (System.nanoTime() - start) / 1000000
                                val peers = connection.serverCertificates.firstOrNull() as? X509Certificate
                                val addresses = InetAddress.getAllByName(parsed.host.removeSurrounding("[", "]"))
                                    .mapNotNull { it.hostAddress }.distinct().joinToString(", ")
                                buildList {
                                    add(resources.getString(R.string.craka_network_result, status, duration))
                                    add(resources.getString(R.string.craka_network_dns, addresses))
                                    peers?.let { cert ->
                                        val short = java.text.DateFormat.getDateTimeInstance().format(cert.notAfter)
                                        add(resources.getString(R.string.craka_network_valid, short))
                                        add(sha256Fingerprint(cert.encoded))
                                    }
                                }.joinToString("\n")
                            } finally {
                                connection.disconnect()
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        result = e.localizedMessage.orEmpty().take(240)
                    } finally {
                        busy = false
                    }
                }
            }
            if (busy) CrakaText(stringResource(R.string.craka_wait), color = Muted)
            result?.let { report ->
                CrakaText(report, color = Mint, mono = true)
                Action(stringResource(R.string.craka_copy)) {
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                        ClipData.newPlainText(resources.getString(R.string.craka_audit), report),
                    )
                }
            }
        }
    }
}

internal fun showHomeSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal fun openAndroidHome(context: Context) {
    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    @Suppress("DEPRECATION")
    val candidates = context.packageManager.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
        .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
        .filter { it.packageName != context.packageName && it.packageName != "dev.omalauncher" }
    val target = candidates.firstOrNull { it.packageName == "com.sec.android.app.launcher" } ?: candidates.firstOrNull()
    if (target != null && runCatching { context.startActivity(home.setComponent(target)) }.isSuccess) return
    showHomeSettings(context)
}

private fun addCrakaTile(context: Context) {
    if (Build.VERSION.SDK_INT >= 33) {
        context.getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(context, DesktopTile::class.java),
            context.getString(R.string.craka_tile),
            android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_craka_tile),
            context.mainExecutor,
        ) {}
    } else {
        Toast.makeText(context, R.string.craka_tile_hint, Toast.LENGTH_LONG).show()
    }
}

class DesktopTile : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        if (isLocked) unlockAndRun(::switchDesktop) else switchDesktop()
    }

    private fun switchDesktop() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(SWITCH_ANDROID, MainActivity.crakaVisible)
            .setAction(SWITCH_ACTION)
        if (Build.VERSION.SDK_INT >= 34) {
            val launch = PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(launch)
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    internal companion object {
        const val SWITCH_ACTION = "io.craka.os.SWITCH_DESKTOP"
        const val SWITCH_ANDROID = "craka.showAndroid"
    }
}
