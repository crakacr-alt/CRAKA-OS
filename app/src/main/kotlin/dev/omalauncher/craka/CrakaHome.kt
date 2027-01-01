package dev.omalauncher.craka

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.LinuxState
import dev.omalauncher.ui.home.AppHit
import dev.omalauncher.ui.home.allApps
import dev.omalauncher.ui.home.icons
import dev.omalauncher.ui.home.open
import dev.omalauncher.ui.settings.SettingsPage

@Composable
internal fun CrakaHome(
    runtime: Runtime,
    openOwl: () -> Unit,
    openAndroid: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val roomForColumns = LocalConfiguration.current.screenWidthDp >= 652
    val appearance = runtime.aura.appearance
    val cli = LocalCrakaCli.current
    val backdrop = if (appearance.enabled && !cli) auraWallpaper(runtime) else null
    val store = remember(context) { ProfileStore.get(context) }
    val profiles by store.profiles.collectAsState()
    val activeId by store.active.collectAsState()
    val selected = profiles.firstOrNull { it.id == activeId } ?: profiles.firstOrNull()
    val linux by runtime.bootstrap.state.collectAsState()
    val installWorkspace = { CrakaActivity.open(context, CrakaActivity.SETUP) }
    val installMissing = linux == LinuxState.NotInstalled
    var drawer by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf("android") }
    var command by rememberSaveable { mutableStateOf("") }
    val showPanel: (String) -> Unit = { CrakaActivity.open(context, it) }
    val dispatchPrompt: () -> Unit = {
        val message = command.trim()
        if (message.isNotEmpty()) {
            CrakaActivity.open(context, CrakaActivity.AI, message)
            command = ""
        }
    }

    BackHandler(drawer) { drawer = false }
    Column(
        Modifier.fillMaxSize().then(if (cli) Modifier else Modifier.background(Backdrop)).safeDrawingPadding().imePadding()
            .padding(start = 16.dp, end = 16.dp, top = 7.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CrakaText(
                when {
                    drawer -> stringResource(R.string.craka_apps)
                    roomForColumns -> stringResource(R.string.app_name) + " · " + stringResource(R.string.craka_workspace)
                    else -> stringResource(R.string.craka_workspace)
                },
                Modifier.weight(1f), size = 17, bold = true, maxLines = 1,
            )
            Action(stringResource(R.string.craka_owl), onClick = openOwl)
            Action(stringResource(R.string.craka_android), onClick = openAndroid)
        }
        if (drawer) {
            CrakaDrawer(runtime, mode, { mode = it }, Modifier.weight(1f)) { drawer = false }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (roomForColumns) {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1.05f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Infrastructure(selected?.label, selected?.host, profiles.size, showPanel)
                            SetupStrip(linux, installMissing, installWorkspace, runtime)
                        }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            WorkCards(runtime, showPanel)
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Identity(appearance, backdrop)
                        SetupStrip(linux, installMissing, installWorkspace, runtime)
                        Infrastructure(selected?.label, selected?.host, profiles.size, showPanel)
                        WorkCards(runtime, showPanel)
                    }
                }
            }
        }
        if (!drawer) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(command, { command = it }, stringResource(R.string.craka_prompt), Modifier.weight(1f), onSubmit = dispatchPrompt)
                Action(stringResource(R.string.craka_send), highlight = true, enabled = command.isNotBlank(), onClick = dispatchPrompt)
            }
        }
        val appLabel = stringResource(if (drawer) R.string.craka_home else R.string.craka_apps_short)
        val terminalLabel = stringResource(R.string.craka_terminal_short)
        val filesLabel = stringResource(R.string.craka_files)
        val settingsLabel = stringResource(R.string.craka_settings)
        Column(Modifier.fillMaxWidth()) {
            if (roomForColumns) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action(appLabel, Modifier.weight(1f), highlight = drawer) { drawer = !drawer }
                Action(terminalLabel, Modifier.weight(1f)) { runtime.terminal(null, resources.getString(R.string.craka_terminal)) }
                Action(filesLabel, Modifier.weight(1f)) { runtime.openFiles() }
                Action(settingsLabel, Modifier.weight(1f)) { showPanel(CrakaActivity.SETTINGS) }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Action(appLabel, Modifier.weight(1f), highlight = drawer) { drawer = !drawer }
                    Action(terminalLabel, Modifier.weight(1f)) { runtime.terminal(null, resources.getString(R.string.craka_terminal)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Action(filesLabel, Modifier.weight(1f)) { runtime.openFiles() }
                    Action(settingsLabel, Modifier.weight(1f)) { showPanel(CrakaActivity.SETTINGS) }
                }
            }
        }
    }
}

@Composable
private fun Identity(appearance: AuraAppearance, backdrop: android.graphics.Bitmap?) {
    if (LocalCrakaCli.current) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText("CRAKA OS :: tools", color = CliAccent, mono = true, size = 20, bold = true)
            CrakaText(stringResource(R.string.craka_edition_community), color = CliCyan, mono = true, size = 12)
        }
        return
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Panel)) {
        if (appearance.enabled) AuraSurface(appearance, backdrop, Modifier.matchParentSize(), shade = .28f)
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            CrakaText(stringResource(R.string.app_name), size = 31, bold = true)
            CrakaText(stringResource(R.string.craka_edition_community), color = Blue, size = 13)
        }
    }
}

@Composable
private fun SetupStrip(linux: LinuxState, installMissing: Boolean, install: () -> Unit, runtime: Runtime) {
    if (linux == LinuxState.Installed || linux == LinuxState.Checking) return
    SurfaceCard(Modifier.fillMaxWidth()) {
        CrakaText(stringResource(R.string.craka_setup), color = Mint, bold = true)
        when (linux) {
            is LinuxState.Installing -> CrakaText(linux.step, color = Blue, maxLines = 2)
            is LinuxState.Failed -> CrakaText(linux.message, color = Pink, maxLines = 3)
            else -> CrakaText(stringResource(R.string.craka_setup_body), color = Muted, size = 12)
        }
        val label = if (installMissing) R.string.craka_setup_install else R.string.craka_setup_progress
        Action(stringResource(label), Modifier.fillMaxWidth(), highlight = true) {
            if (installMissing) {
                runtime.finishWelcome()
                install()
            } else {
                install()
            }
        }
    }
}

@Composable
private fun Infrastructure(
    name: String?,
    host: String?,
    count: Int,
    open: (String) -> Unit,
) {
    SurfaceCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            CrakaText(stringResource(R.string.craka_servers), color = Blue, size = 16, bold = true)
            CrakaText(count.toString(), color = Muted, mono = true)
        }
        CrakaText(name ?: stringResource(R.string.craka_no_profile), size = 15, bold = true, maxLines = 1)
        if (!host.isNullOrBlank()) CrakaText(host, size = 12, color = Muted, mono = true, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Action(stringResource(R.string.craka_profiles), Modifier.weight(1f)) { open(CrakaActivity.SERVERS) }
            Action(stringResource(R.string.craka_ssh), Modifier.weight(0.7f)) { open(CrakaActivity.SSH) }
            Action(stringResource(R.string.craka_sftp), Modifier.weight(0.7f)) { open(CrakaActivity.FILES) }
        }
    }
}

@Composable
private fun WorkCards(runtime: Runtime, open: (String) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        SurfaceCard(Modifier.weight(1f), Color(0xFF1F1A33), { open(CrakaActivity.AI) }) {
            CrakaText(stringResource(R.string.craka_ai), color = Violet, size = 16, bold = true)
            CrakaText(stringResource(R.string.craka_ai_local), color = Muted, size = 12, maxLines = 1)
        }
        SurfaceCard(Modifier.weight(1f), Color(0xFF2C1C29), { context.startActivity(senkoConversationIntent(context)) }) {
            CrakaText(stringResource(R.string.assistant_title), color = Pink, size = 16, bold = true)
            CrakaText(stringResource(R.string.assistant_idle), color = Muted, size = 12, maxLines = 1)
        }
    }
    Action(stringResource(R.string.craka_vision_open), Modifier.fillMaxWidth().heightIn(min = 48.dp), highlight = true) { openCrakaVision(context) }
    SurfaceCard(Modifier.fillMaxWidth(), Color(0xFF101A22), { runtime.terminal(null, resources.getString(R.string.craka_terminal)) }) {
        CrakaText(stringResource(R.string.craka_terminal), color = Mint, size = 16, bold = true)
        CrakaText(
            if (runtime.linuxRunning) "craka@arch ~ $" else stringResource(R.string.craka_linux_off),
            color = Muted, size = 12, mono = true,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Action(stringResource(R.string.craka_editor), Modifier.weight(1f)) { runtime.edit() }
        Action(stringResource(R.string.craka_git), Modifier.weight(.7f)) {
            open(CrakaActivity.GIT)
        }
        Action(stringResource(R.string.craka_network), Modifier.weight(1f)) { open(CrakaActivity.NETWORK) }
    }
}

@Composable
private fun CrakaDrawer(runtime: Runtime, mode: String, onMode: (String) -> Unit, modifier: Modifier, close: () -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    val list = allApps(runtime).filter {
        (mode == "all" || (it is AppHit.Android || it is AppHit.Shortcut) == (mode == "android")) &&
            it.label.contains(search.trim(), ignoreCase = true)
    }.sortedBy { it.label.lowercase() }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(search, { search = it }, stringResource(R.string.craka_find_app), Modifier.fillMaxWidth(), onSubmit = {
            list.firstOrNull()?.let { it.open(runtime); close() }
        })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Action(stringResource(R.string.craka_android), Modifier.weight(1f), mode == "android") { onMode("android") }
            Action(stringResource(R.string.craka_linux), Modifier.weight(1f), mode == "linux") { onMode("linux") }
            Action(stringResource(R.string.craka_all), Modifier.weight(1f), mode == "all") { onMode("all") }
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(74.dp), modifier = Modifier.fillMaxSize()) {
            items(list, key = { it.key }) { hit ->
                Column(
                    Modifier.height(87.dp).clickable { hit.open(runtime); close() }.padding(5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    hit.icons(runtime).first?.let { Image(it, null, Modifier.size(42.dp)) }
                        ?: Box(Modifier.size(42.dp).background(Panel, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            CrakaText(hit.label.take(1), bold = true, color = Blue)
                        }
                    CrakaText(hit.label, maxLines = 2, size = 11)
                }
            }
        }
    }
}

@Composable
internal fun Field(
    value: String,
    update: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    transform: VisualTransformation = VisualTransformation.None,
    onSubmit: (() -> Unit)? = null,
    password: Boolean = false,
) {
    val cli = LocalCrakaCli.current
    BasicTextField(
        value, update,
        modifier.then(if (cli) Modifier.cliChrome() else Modifier.background(Panel, RoundedCornerShape(12.dp))).heightIn(min = 48.dp),
        textStyle = TextStyle(color = Ink, fontSize = 14.sp, lineHeight = 19.sp, fontFamily = if (cli) FontFamily.Monospace else FontFamily.SansSerif),
        cursorBrush = SolidColor(if (cli) CliAccent else Blue), singleLine = lines == 1, minLines = lines,
        visualTransformation = transform,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = !password,
            keyboardType = if (password) androidx.compose.ui.text.input.KeyboardType.Password else androidx.compose.ui.text.input.KeyboardType.Text,
            imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
        decorationBox = { input ->
            Box(Modifier.fillMaxWidth().padding(11.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) CrakaText(placeholder, color = Muted, size = 13)
                input()
            }
        },
    )
}

internal fun Context.openWeb(url: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { startActivity(intent) }
}
