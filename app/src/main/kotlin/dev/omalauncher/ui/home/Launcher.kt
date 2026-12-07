package dev.omalauncher.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.omalauncher.craka.CrakaActivity
import dev.omalauncher.craka.CrakaText
import dev.omalauncher.craka.CliAccent
import dev.omalauncher.craka.CliCyan
import dev.omalauncher.ui.tile
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.omalauncher.linux.ComputerLink
import dev.omalauncher.ui.settings.LinkComputerScreen
import dev.omalauncher.Runtime
import dev.omalauncher.theme.Style
import dev.omalauncher.theme.StyleStore
import dev.omalauncher.widgets.HomeStore
import dev.omalauncher.widgets.checkSecretsCommand
import dev.omalauncher.widgets.editWidgetCommand
import dev.omalauncher.widgets.publishWidgetCommand
import dev.omalauncher.widgets.reviewSharedWidgetCommand
import dev.omalauncher.widgets.render.Backdrop
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dev.omalauncher.R
import dev.omalauncher.widgets.render.LocalBackdrop
import dev.omalauncher.widgets.render.LocalHomeCovered
import dev.omalauncher.widgets.render.LocalInputFocus
import dev.omalauncher.widgets.render.LocalMenuOpened
import dev.omalauncher.ui.EdgeGap
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.LeftToRight
import dev.omalauncher.ui.Mono
import dev.omalauncher.ui.Palette
import dev.omalauncher.ui.PanelGap
import dev.omalauncher.ui.ReadingWidth
import dev.omalauncher.ui.TextSize
import dev.omalauncher.ui.frame
import dev.omalauncher.ui.holdsKeys
import dev.omalauncher.ui.keysRoot
import dev.omalauncher.ui.settings.SetupScreen
import dev.omalauncher.ui.store.ShareWidgetScreen
import dev.omalauncher.ui.store.SharedWidgetScreen
import dev.omalauncher.craka.AuraBackdrop
import dev.omalauncher.craka.CliDesktopBackground
import dev.omalauncher.craka.cliChrome
import dev.omalauncher.craka.auraWorkspaceEnabled
import dev.omalauncher.craka.LocalWorkspaceGlass
import dev.omalauncher.craka.WorkspaceGlass
import dev.omalauncher.craka.WorkspaceSkin
import dev.omalauncher.craka.auraWallpaper
import dev.omalauncher.craka.rememberAuraFrame
import dev.omalauncher.craka.workspaceLens

@Composable
fun LauncherRoot(
    runtime: Runtime,
    state: LauncherState,
    onTools: () -> Unit,
) {
    state.bindScope()
    val ready = runtime.launcherReady
    // With our live wallpaper active the window is transparent and Android draws the wallpaper behind it.
    val showOwnBackground = !ready || !runtime.themes.liveWallpaperActive && runtime.themes.wallpaper == null
    Box(
        Modifier
            .fillMaxSize()
            .then(if (showOwnBackground) Modifier.background(Palette.background) else Modifier)
            .keysRoot(),
    ) {
        if (ready) DesktopScreen(runtime, state, onTools) else SetupScreen(runtime)
    }
}

@Composable
private fun BoxScope.DesktopScreen(runtime: Runtime, state: LauncherState, onTools: () -> Unit) {
    val aura = runtime.aura
    val appearance = aura.appearance
    val borealis = appearance.skin == WorkspaceSkin.Borealis
    val hasCustom = remember(aura.revision, appearance.useCustomBackdrop) { aura.custom }
    val live = runtime.themes.liveWallpaperActive
    val bitmap = if (!live || hasCustom || borealis) auraWallpaper(runtime) else null
    val cli = borealis && state.showWorkspace
    val glassEnabled = auraWorkspaceEnabled(appearance.enabled)
    val scene = aura.isBorealisArtwork(bitmap)
    val offset = remember(state) { { state.wallpaperOffset } }
    val frame = rememberAuraFrame(
        appearance.effects,
        visible = bitmap != null && (scene || glassEnabled) && !state.homeCovered &&
            !runtime.terminals.typing && runtime.widgets.openScreen == null,
        animate = !cli && scene && !appearance.reducedMotion,
    )
    if (cli) Box(Modifier.fillMaxSize().background(CliDesktopBackground))
    if (bitmap != null && (!cli || glassEnabled)) {
        AuraBackdrop(bitmap, scene, appearance.effects, frame, offset, Modifier.fillMaxSize())
        if (cli) Box(Modifier.fillMaxSize().background(CliDesktopBackground.copy(alpha = .38f)))
    }
    val glass = if (glassEnabled && bitmap != null) WorkspaceGlass(appearance, bitmap, offset, scene, frame) else null
    CompositionLocalProvider(LocalWorkspaceGlass provides glass) {
        DesktopContent(runtime, state, borealis, onTools)
    }
}

@Composable
private fun BoxScope.DesktopContent(runtime: Runtime, state: LauncherState, borealis: Boolean, onTools: () -> Unit) {
    val context = LocalContext.current
    val glass = LocalWorkspaceGlass.current
    BackHandler {
        when {
            state.shared != null -> state.shared = null
            state.sharing != null -> state.sharing = null
            runtime.widgets.openScreen != null -> runtime.widgets.openScreen = null
            state.pulled != null -> state.closePull()
            else -> state.close()
        }
    }

    val panelShown by remember(state) { derivedStateOf { state.drawer.value > 0.01f } }
    val workspace = borealis && state.showWorkspace
    val workspaceScroll = rememberScrollState()
    val workspaceBarRoom = with(LocalDensity.current) {
        state.barHeight.takeIf { it > 0 }?.toDp() ?: (PromptBarHeight + 20.dp)
    }
    if (workspace || !state.faceShowing) SystemBarFrames()
    val covered = remember(state) { { state.homeCovered || runtime.widgets.openScreen != null } }
    val backdrop = remember(runtime, state) { Backdrop({ runtime.themes.background }, { state.wallpaperOffset }) }
    CompositionLocalProvider(LocalHomeCovered provides covered, LocalBackdrop provides backdrop) {
        HomeScreen(runtime, state, Modifier.fillMaxSize().placedWhile { !workspace }, visible = !workspace)
        if (workspace && !panelShown && !runtime.terminals.typing && state.pulled == null && runtime.widgets.openScreen == null) {
            CompositionLocalProvider(dev.omalauncher.craka.LocalCrakaCli provides true) {
                LinuxWorkspace(
                    runtime, state,
                    Modifier.safePadding().imePadding().padding(top = DesktopHeaderSpace, bottom = BorealisDockRoom + workspaceBarRoom),
                    scrollState = workspaceScroll,
                )
            }
        }
    }

    val drawerOpen by remember(state) { derivedStateOf { state.drawer.value >= 1f } }
    LaunchedEffect(panelShown) { if (!panelShown) state.query = "" }

    fun launch(hit: AppHit) {
        state.query = ""
        state.closeNow()
        hit.open(runtime)
    }

    val handlers =
        remember(runtime, state, context) {
            AppHandlers(
                launch = ::launch,
                pin = { hit ->
                    when (hit) {
                        is AppHit.Linux -> runtime.widgets.shortcuts.addLinux(hit.app, state.currentPage)
                        is AppHit.Android -> runtime.widgets.shortcuts.addAndroid(hit.app, state.currentPage)
                        is AppHit.Shortcut -> runtime.widgets.shortcuts.addAndroidShortcut(hit.shortcut, state.currentPage)
                        is AppHit.Owl -> runtime.widgets.shortcuts.addOwl(hit.spec, state.currentPage)
                    }
                    state.close()
                },
                info = { app ->
                    state.closeNow()
                    runtime.androidApps.openInfo(app)
                },
                uninstall = { app -> runtime.androidApps.uninstall(app) },
                remove = { shortcut ->
                    runtime.androidApps.remove(shortcut)
                    runtime.widgets.shortcuts.removeAndroidShortcut(shortcut)
                },
                shortcuts = { app -> shortcutMenu(runtime, app, page = { state.currentPage }, onOpen = state::closeNow, onPinned = state::close) },
                edit = { spec ->
                    state.closeNow()
                    state.withAgent(runtime, "Edit ${spec.name}") { editWidgetCommand(it, spec) }
                },
                voice = { spec ->
                    state.closeNow()
                    runtime.editByVoice(spec)
                },
                share = { spec ->
                    state.closeNow()
                    state.sharing = spec
                },
                removeOwl = { spec -> runtime.widgets.removeWidget(spec) },
            )
        }

    LaunchedEffect(handlers) { runtime.widgets.appHandlers = handlers }

    val drawer = runtime.widgets.drawerPanel()
    val shownPanels by remember(state, drawer) {
        derivedStateOf { setOfNotNull(drawer?.takeIf { state.drawer.value > 0f }, state.pulled?.takeIf { state.pull.value > 0f }) }
    }
    LaunchedEffect(shownPanels) { runtime.widgets.shownPanels = shownPanels }
    LaunchedEffect(state) {
        runtime.widgets.panelCloses.collect { name ->
            if (name == state.pulled) state.closePull() else if (name == runtime.widgets.drawerPanel()) state.close()
        }
    }

    if (panelShown) {
        val opacity = drawer?.let { runtime.widgets.panelInstance(it)?.second?.panelOpacity() } ?: 0.97f
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = state.drawer.value.coerceAtMost(1f)
                    // A full-screen offscreen buffer each frame of the slide was most of a slow tablet's GPU time.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .then(
                    if (glass != null && opacity >= .8f) Modifier.workspaceLens(glass, Palette.background.copy(alpha = .80f))
                    else Modifier.background(Palette.background.copy(alpha = opacity)),
                )
                .focusProperties { canFocus = false }
                .clickable { state.close() }
                .drawerSwipe(state),
        )
    }
    val locked = runtime.terminals.locked
    val side = if (borealis) null else homeSide()
    if (side != null && !panelShown) {
        if (!runtime.terminals.typing) {
            CompositionLocalProvider(LocalBackdrop provides backdrop) {
                LeftToRight {
                    SideRail(runtime, state, handlers, side, Modifier.fillMaxSize().graphicsLayer { translationX = state.barShift() * size.width }.safePadding().lockedTaps(locked))
                }
            }
        }
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .safePadding()
                .imePadding()
                .then(if (side != null) Modifier.wrapContentWidth().widthIn(max = ReadingWidth) else Modifier),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val slide =
                    Modifier.graphicsLayer {
                        val progress = state.drawer.value
                        alpha = progress.coerceAtMost(1f)
                        // ModulateAlpha took a Galaxy Tab A8's slide from 40 ms a frame to 21.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        translationY = (1f - progress) * size.height * 0.6f
                    }
                val release = remember(state) { { state.promptRequest = PromptRequest.Release } }
                // Composing and measuring the drawer's list on each opening held a Galaxy Tab A8's first frame for 120-220 ms.
                var drawerKept by remember(drawer) { mutableStateOf(false) }
                LaunchedEffect(drawer, panelShown) { if (panelShown) drawerKept = true }
                if ((panelShown || drawerKept) && drawer != null) {
                    val keys = if (panelShown) Modifier.holdsKeys(enters = false, traps = false) else Modifier
                    val hidden = remember(state) { { state.drawer.value <= 0.01f } }
                    CompositionLocalProvider(LocalMenuOpened provides release) {
                        UpPanel(runtime, state, drawer, hidden, Modifier.placedWhile { panelShown }.then(slide).then(keys))
                    }
                }
            }
            if (!runtime.terminals.typing || runtime.terminals.keyboardLeaving) {
                Column(Modifier.graphicsLayer { if (!panelShown && !workspace) translationX = state.barShift() * size.width }) {
                    CompositionLocalProvider(LocalBackdrop provides backdrop) {
                        // Compose's focus search doesn't go between the strip and home's tiles.
                        if (workspace && !panelShown) {
                            BorealisDock(runtime, state, Modifier.homeSwipe(runtime, state, enabled = !locked).lockedTaps(locked)
                                .focusRequester(state.stripEntry).focusGroup(), cli = true)
                        } else if (LauncherStyle.recentApps && !drawerOpen) {
                            RecentStrip(
                                runtime,
                                Modifier
                                    .leavesWith(state)
                                    .homeSwipe(runtime, state, enabled = !locked)
                                    .lockedTaps(locked)
                                    .focusRequester(state.stripEntry)
                                    .focusGroup(),
                                home = state.homeEntry,
                            )
                        }
                        PromptBar(runtime, state, modifier = Modifier.homeSwipe(runtime, state, enabled = !locked).lockedTaps(locked), localWorkspace = borealis, cli = workspace && !panelShown)
                    }
                }
            }
        }
    }

    if (!panelShown && (borealis || !state.faceShowing) && !state.homeCovered && state.pulled == null &&
        !runtime.terminals.typing && runtime.widgets.openScreen == null) {
        DesktopHeader(borealis, workspace, { state.showWorkspace = !state.showWorkspace }, onTools)
    }
    HomeMenu(runtime, state)
    PulledPanel(runtime, state)
    ThemesOverlay(runtime, state)
    FileErrors(listOf(StyleStore.FILE to runtime.style.errors, HomeStore.FILE to runtime.widgets.home.errors) + runtime.gestureProblems())
}

internal val DesktopHeaderSpace = 57.dp

@Composable
private fun BoxScope.DesktopHeader(borealis: Boolean, workspace: Boolean, switchWorkspace: () -> Unit, onTools: () -> Unit) {
    val context = LocalContext.current
    if (workspace) {
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .padding(start = EdgeGap, end = EdgeGap, top = 5.dp).cliChrome().height(48.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            CliHeaderTab("[>_]", CliCyan, Modifier.weight(.65f), switchWorkspace)
            CliHeaderTab(stringResource(R.string.craka_borealis_name), CliCyan, Modifier.weight(1.2f), switchWorkspace)
            CrakaText("|", color = CliCyan, mono = true, size = 12)
            CliHeaderTab("Linux", CliAccent, Modifier.weight(1f), null)
            CrakaText("|", color = CliCyan, mono = true, size = 12)
            CliHeaderTab("AURA", CliCyan, Modifier.weight(.9f)) { CrakaActivity.open(context, CrakaActivity.AURA) }
            CrakaText("|", color = CliCyan, mono = true, size = 12)
            CliHeaderTab(stringResource(R.string.craka_tools), CliCyan, Modifier.weight(1.5f), onTools)
        }
        return
    }
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .padding(start = EdgeGap, end = EdgeGap, top = 5.dp)
            .then(if (workspace) Modifier.cliChrome() else Modifier.tile())
            .height(48.dp)
            .padding(start = 9.dp, end = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_craka_app), contentDescription = null, modifier = Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
        CrakaText(
            stringResource(if (workspace) R.string.app_name else if (borealis) R.string.craka_borealis_name else R.string.app_name), Modifier.weight(1f).padding(start = 4.dp),
            color = if (workspace) BorealisMint else Palette.foreground, size = 14, bold = true, maxLines = 1, mono = workspace,
        )
        if (borealis) HeaderAction(stringResource(if (workspace) R.string.craka_desk_widgets else R.string.craka_linux), BorealisMint, switchWorkspace)
        HeaderAction(stringResource(R.string.craka_aura_short), if (borealis) BorealisMint else Palette.accent) { CrakaActivity.open(context, CrakaActivity.AURA) }
        HeaderAction(stringResource(R.string.craka_tools), Palette.foreground, onTools)
    }
}

@Composable
private fun CliHeaderTab(label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier, action: (() -> Unit)?) {
    Box(modifier.height(48.dp).then(if (action != null) Modifier.clickable(onClick = action) else Modifier),
        contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CrakaText(label, color = color, mono = true, bold = action == null, size = 12, maxLines = 1)
            if (action == null) Box(Modifier.width(28.dp).height(2.dp).background(color))
        }
    }
}

@Composable
private fun HeaderAction(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        Modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        CrakaText(label, color = color, size = 13, bold = true, maxLines = 1)
    }
}

@Composable
private fun FileErrors(files: List<Pair<String, List<String>>>) {
    var hidden by remember { mutableStateOf(emptySet<String>()) }
    val shown = files.map { (name, errors) -> name to errors.filterNot { "$name: $it" in hidden } }.filter { it.second.isNotEmpty() }
    if (shown.isEmpty()) return
    Box(Modifier.fillMaxSize().safePadding().padding(PanelGap), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = ReadingWidth).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PanelGap)) {
            for ((name, errors) in shown) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .frame(2.dp, Palette.red, Palette.background)
                        .clickable { hidden = hidden + errors.map { "$name: $it" } }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    BasicText(pluralStringResource(R.plurals.home_file_problems, errors.size, name, errors.size), style = Mono.copy(color = Palette.red))
                    for (line in errors.take(MAX_ERRORS)) BasicText(line, style = Mono.copy(fontSize = TextSize.Small))
                    val more = errors.size - MAX_ERRORS
                    BasicText(
                        if (more > 0) pluralStringResource(R.plurals.home_file_problems_more, more, more) else stringResource(R.string.home_file_problems_hide),
                        style = Mono.copy(color = Palette.muted, fontSize = TextSize.Small),
                    )
                }
            }
        }
    }
}

private const val MAX_ERRORS = 3

@Composable
private fun ThemesOverlay(
    runtime: Runtime,
    state: LauncherState,
) {
    runtime.widgets.screenInstance()?.let { (spec, inst) ->
        CompositionLocalProvider(LocalInputFocus provides true) {
            WidgetScreenPanel(spec, inst, onDismiss = { runtime.widgets.openScreen = null })
        }
    }
    state.shared?.let { link ->
        if (ComputerLink.Invite.isInvite(link)) {
            LinkComputerScreen(runtime, link, onDismiss = { state.shared = null })
            return@let
        }
        SharedWidgetScreen(
            runtime.widgets,
            link,
            state.currentPage,
            onReview = { path -> state.withAgent(runtime, "Review widget") { reviewSharedWidgetCommand(it, path) } },
            onDismiss = { state.shared = null },
        )
    }
    state.sharing?.let { spec ->
        ShareWidgetScreen(
            spec,
            // Only your own: a widget from the store or from someone else isn't yours to submit.
            onPublish =
                if (!runtime.widgets.isOwnWidget(spec)) {
                    null
                } else {
                    {
                        state.sharing = null
                        state.withAgent(runtime, "Publish ${spec.name}") { publishWidgetCommand(it, spec) }
                    }
                },
            onCheck = {
                state.sharing = null
                state.withAgent(runtime, "Check ${spec.name}") { checkSecretsCommand(it, spec) }
            },
            onDismiss = { state.sharing = null },
        )
    }
}

@Composable
private fun Modifier.safePadding() = windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))

@Composable
private fun SystemBarFrames() {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val status = WindowInsets.statusBars
    val nav = WindowInsets.navigationBars
    with(density) {
        val top = status.getTop(density).toDp()
        val bottom = nav.getBottom(density).toDp()
        // Three-button navigation stands at a side in a phone's landscape.
        val left = nav.getLeft(density, direction).toDp()
        val right = nav.getRight(density, direction).toDp()
        val status = Style.STATUS_BAR
        val navigation = Style.NAVIGATION_BAR
        Box(Modifier.fillMaxSize()) {
            fun Dp.band() = takeIf { it >= 8.dp }
            val across = Modifier.fillMaxWidth()
            top.band()?.let { Band(across.align(Alignment.TopCenter).height(it), status) { w -> Rect(0f, size.height - w, size.width, size.height) } }
            bottom.band()?.let { Band(across.align(Alignment.BottomCenter).height(it), navigation) { w -> Rect(0f, 0f, size.width, w) } }
            val between = Modifier.fillMaxSize().padding(top = top + EdgeGap, bottom = bottom + EdgeGap)
            left.band()?.let { Band(between.wrapContentWidth(AbsoluteAlignment.Left).width(it), navigation) { w -> Rect(size.width - w, 0f, size.width, size.height) } }
            right.band()?.let { Band(between.wrapContentWidth(AbsoluteAlignment.Right).width(it), navigation) { w -> Rect(0f, 0f, w, size.height) } }
        }
    }
}

@Composable
private fun Band(
    modifier: Modifier,
    bar: Style.Bar,
    line: DrawScope.(width: Float) -> Rect,
) {
    val fill = LauncherStyle.barFill(bar) ?: return
    val border = LauncherStyle.barLine(bar)
    val width = LauncherStyle.barLineWidth(bar)
    Box(
        modifier.background(fill).drawBehind {
            if (border == null || width == 0.dp) return@drawBehind
            val r = line(width.toPx())
            drawRect(border, r.topLeft, r.size)
        },
    )
}

@Composable
private fun Modifier.placedWhile(shown: () -> Boolean): Modifier {
    val kept = remember { arrayOfNulls<Constraints>(1) }
    return layout { measurable, constraints ->
        val show = shown()
        if (show || kept[0] == null) kept[0] = constraints
        val placeable = measurable.measure(kept[0]!!)
        layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) {
            if (show) placeable.place(0, 0)
        }
    }
}

private fun Modifier.leavesWith(state: LauncherState): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = if (state.drawer.value > 0.01f) 0 else placeable.height
        layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
    }.graphicsLayer {
        val out = (state.drawer.value * 2f).coerceIn(0f, 1f)
        alpha = 1f - out
        translationY = out * size.height
    }
