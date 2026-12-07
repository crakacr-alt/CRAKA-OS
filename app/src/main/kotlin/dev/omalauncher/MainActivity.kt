package dev.omalauncher

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Intent
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.BackHandler

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.craka.CrakaActivity
import dev.omalauncher.craka.CrakaHome
import dev.omalauncher.craka.LauncherRecovery
import dev.omalauncher.craka.RecoveryHome
import kotlinx.coroutines.delay
import dev.omalauncher.craka.workspaceUri

import kotlinx.coroutines.withTimeoutOrNull
import dev.omalauncher.craka.DesktopTile
import dev.omalauncher.craka.openAndroidHome
import dev.omalauncher.craka.WorkspaceSkin
import kotlinx.coroutines.Job
import kotlin.math.abs
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import dev.omalauncher.ui.BrowserPages
import dev.omalauncher.ui.ImagePicker
import dev.omalauncher.ui.WidgetAsks
import dev.omalauncher.ui.Palette
import dev.omalauncher.theme.Style
import dev.omalauncher.ui.KeyIndicated
import dev.omalauncher.ui.LauncherDirection
import dev.omalauncher.ui.keyPressed
import dev.omalauncher.ui.keysFocused
import dev.omalauncher.ui.keysStartAgain
import dev.omalauncher.ui.movesFocus
import dev.omalauncher.ui.home.panelOf
import dev.omalauncher.ui.LauncherStyle
import dev.omalauncher.ui.SystemBarsEffect
import dev.omalauncher.ui.applySystemBars
import dev.omalauncher.ui.showStatusBar
import dev.omalauncher.ui.home.LauncherRoot
import dev.omalauncher.ui.home.LauncherState
import dev.omalauncher.ui.home.PromptRequest
import dev.omalauncher.widgets.market.Share
import dev.omalauncher.system.AppLanguage

class MainActivity : ComponentActivity() {
    private val runtime get() = (application as App).runtime
    private val state = LauncherState()
    private val imagePicker = ImagePicker(this) { runtime }
    private val asks = WidgetAsks(this)
    private var recoveryMode = false
    private var startupHealthy = false
    private val recovery by lazy { LauncherRecovery(this) }
    private var owlVisible by mutableStateOf(true)
    private var workspaceNavigation: Job? = null
    private var switchGesture: Pair<Int, Int>? = null
    private var startTouch = FloatArray(4)
    private var swallowTouch = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        AppLanguage.applyTo(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // While a backup or device transfer runs, Android gives the process a plain Application, and Home starts this activity in it anyway.
        if (application !is App) {
            finish()
            return
        }
        recoveryMode = recovery.begin()
        startupHealthy = false
        if (recoveryMode) {
            setContent {
                RecoveryHome {
                    recovery.select(false)
                    recreate()
                }
            }
            return
        }
        applySystemBars(this, Palette.isLight)
        runtime.finishWelcome()
        runtime.start()
        state.onSettings = { page, homePage -> runtime.openSettings(page, homePage) }
        setContent {
            LaunchedEffect(Unit) {
                delay(3000)
                recovery.healthy()
                startupHealthy = true
            }
            BackHandler(!owlVisible) { owlVisible = true }
            if (owlVisible) {
                KeyIndicated {
                    LauncherDirection { LauncherRoot(runtime, state, onTools = { owlVisible = false }) }
                }
            } else {
                androidx.compose.runtime.CompositionLocalProvider(dev.omalauncher.craka.LocalCrakaCli provides state.showWorkspace) {
                    dev.omalauncher.craka.CliGlassHost(runtime, state.showWorkspace) {
                        CrakaHome(runtime, openOwl = { owlVisible = true }, openAndroid = { openAndroidHome(this@MainActivity) })
                    }
                }
            }
            SystemBarsEffect(this@MainActivity)
            val fullScreen by remember { derivedStateOf { state.fullScreen && runtime.widgets.openScreen == null } }
            val statusBar = !owlVisible || (LauncherStyle.style[Style.STATUS_BAR_SHOWN] && !fullScreen)
            LaunchedEffect(statusBar) { showStatusBar(this@MainActivity, statusBar) }
        }
        handleDebugExec(intent)
        handleSharedWidget(intent)
        handleDesktopSwitch(intent)
        handleWorkspace(intent)
    }

    private fun handleWorkspace(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) {
            val data = intent.data ?: return
            if (data.scheme != "craka" || data.host != "import" || !data.path.isNullOrEmpty()) return
            val address = data.getQueryParameter("url") ?: return
            val link = runCatching { workspaceUri(address) }.getOrNull() ?: return
            CrakaActivity.open(this, CrakaActivity.PACK, link.toString())
        } else if (intent.action == WORKSPACE_ACTION) {
            owlVisible = true
            workspaceNavigation?.cancel()
            workspaceNavigation = null
            if (intent.getBooleanExtra(WORKSPACE_LINUX, false)) {
                val appearance = runtime.aura.appearance
                if (appearance.skin != WorkspaceSkin.Borealis) {
                    runtime.aura.update(appearance.copy(skin = WorkspaceSkin.Borealis))
                }
                state.openLinuxWorkspace()
                return
            }
            val page = intent.getIntExtra(WORKSPACE_PAGE, 0)
            if (page > 0) workspaceNavigation = lifecycleScope.launch {
                val visiblePage = runtime.widgets.layout.screen.fromMain(page)
                withTimeoutOrNull(8_000) {
                    snapshotFlow { visiblePage in runtime.widgets.pages }.first { it }
                    state.openWidgetPage(visiblePage)
                }
            }
        }
    }

    private fun handleDesktopSwitch(intent: Intent) {
        if (intent.action != DesktopTile.SWITCH_ACTION) return
        if (intent.getBooleanExtra(DesktopTile.SWITCH_ANDROID, false)) {
            window.decorView.post { openAndroidHome(this) }
        } else {
            owlVisible = true
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { switchGesture = null; swallowTouch = false }
            MotionEvent.ACTION_POINTER_DOWN -> {
                switchGesture = if (event.pointerCount == 2) {
                    startTouch = floatArrayOf(event.getX(0), event.getY(0), event.getX(1), event.getY(1))
                    event.getPointerId(0) to event.getPointerId(1)
                } else null
            }
            MotionEvent.ACTION_MOVE -> if (!swallowTouch) {
                switchGesture?.let { (a, b) ->
                    val first = event.findPointerIndex(a)
                    val second = event.findPointerIndex(b)
                    val threshold = 82 * resources.displayMetrics.density
                    if (first >= 0 && second >= 0 &&
                        event.getY(first) - startTouch[1] > threshold &&
                        event.getY(second) - startTouch[3] > threshold &&
                        abs(event.getX(first) - startTouch[0]) < threshold * .7f &&
                        abs(event.getX(second) - startTouch[2]) < threshold * .7f
                    ) {
                        swallowTouch = true
                        val cancelled = MotionEvent.obtain(event)
                        cancelled.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancelled)
                        cancelled.recycle()
                        openAndroidHome(this)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> switchGesture = null
        }
        return swallowTouch || super.dispatchTouchEvent(event)
    }

    companion object {
        private const val WORKSPACE_ACTION = "io.craka.os.SHOW_WORKSPACE"
        private const val WORKSPACE_PAGE = "craka.workspace.page"
        private const val WORKSPACE_LINUX = "craka.workspace.linux"

        internal fun openLinuxWorkspace(context: Context) {
            context.startActivity(Intent(context, MainActivity::class.java).setAction(WORKSPACE_ACTION)
                .putExtra(WORKSPACE_LINUX, true))
        }

        internal fun openWorkspace(context: Context, page: Int?) {
            val intent = Intent(context, MainActivity::class.java).setAction(WORKSPACE_ACTION)
            if (page != null) intent.putExtra(WORKSPACE_PAGE, page)
            context.startActivity(intent)
        }

        internal var crakaVisible = false
            private set
    }

    /** Debug builds: `--es exec foot`, or `--es theme kanagawa` (scripts/collage-captures.sh). */
    private fun handleDebugExec(intent: Intent) {
        if (!BuildConfig.DEBUG) return
        intent.getStringExtra("exec")?.let(runtime::launchApp)
        intent.getStringExtra("theme")?.let { name ->
            lifecycleScope.launch {
                snapshotFlow { runtime.themes.loaded }.first { it }
                runtime.themes.themes.firstOrNull { it.name == name }?.let { runtime.themes.apply(it) }
                    ?: Log.w("debug", "no theme $name")
            }
        }
    }

    /** The store page's "open in Omalauncher" button can't keep a widget link's fragment: it passes the data as the `widget` extra. */
    private fun handleSharedWidget(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        val data = intent.data
        val link =
            intent.getStringExtra("widget")
                ?: data?.takeIf { it.host == Share.HOST && it.path.orEmpty().startsWith(Share.PATH) }?.toString()
                ?: return
        owlVisible = true
        state.shared = link
    }

    override fun onResume() {
        super.onResume()
        crakaVisible = true
        if (recoveryMode) return
        runtime.launcherUpdates.check()
        away = false
        runtime.wm.focus(null)
        runtime.keyboard.imagePicker = imagePicker
        asks.resumed(runtime)
        removeStaleWindowTasks()
        // Android shows pinned shortcuts only to the default home app.
        runtime.androidApps.checkShortcutAccess()
        lifecycleScope.launch { runtime.themes.refreshLiveWallpaper() }
    }

    /** Android's task list goes through the system for each task, a few ms each. */
    private fun removeStaleWindowTasks() {
        lifecycleScope.launch {
            val windows =
                withContext(Dispatchers.IO) {
                    getSystemService(ActivityManager::class.java).appTasks.mapNotNull { task ->
                        val data = runCatching { task.taskInfo?.baseIntent?.data }.getOrNull() ?: return@mapNotNull null
                        if (data.scheme == "omarchy" && data.host == "window") task to data.lastPathSegment else null
                    }
                }
            val stale = windows.filter { (_, handle) -> runtime.wm.windowByHandle(handle) == null }.map { it.first }
            // Android throws on finishing a task that's already gone.
            if (stale.isNotEmpty()) withContext(Dispatchers.IO) { stale.forEach { runCatching { it.finishAndRemoveTask() } } }
        }
    }

    private var away = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (recoveryMode) return
        if (intent.action == Intent.ACTION_MAIN) owlVisible = true
        val nothingOpen =
            state.drawer.value == 0f && state.pulled == null && !state.homeMenuOpen && state.shared == null &&
                state.sharing == null && runtime.widgets.openScreen == null && state.editing == null
        if (!away && nothingOpen && intent.hasCategory(Intent.CATEGORY_HOME)) state.onHomeAgain()
        state.close()
        if (!away) state.closePull()
        state.closeScreens()
        runtime.widgets.openScreen = null
        state.editing = null
        handleDebugExec(intent)
        handleSharedWidget(intent)
        handleDesktopSwitch(intent)
        handleWorkspace(intent)
    }

    // Lint flags super.dispatchKeyEvent: ComponentActivity marks its override @RestrictTo, but Activity's is public API.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (recoveryMode) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) keyPressed(window.decorView)
        if (event.isMetaPressed && event.action == KeyEvent.ACTION_DOWN && shortcut(event.keyCode)) return true
        if (event.keyCode != KeyEvent.KEYCODE_BACK && runtime.terminals.active != null && runtime.keyboard.handle(event)) return true
        if (movesFocus(event.keyCode) && event.action == KeyEvent.ACTION_DOWN) {
            if (keysStartAgain(window.decorView) || !keysFocused(window.decorView) && state.focusHome()) return true
        }
        return super.dispatchKeyEvent(event) || escapeAsBack(event)
    }

    override fun onStart() {
        super.onStart()
        if (recoveryMode) return
        runtime.widgets.homeStarted()
        runtime.screenStarted()
        BrowserPages.started(true)
    }

    /** Android sends the lift of keys held as home goes, like Super, elsewhere. */
    override fun onPause() {
        crakaVisible = false
        super.onPause()
        if (recoveryMode) return
        if (!startupHealthy && (isFinishing || isChangingConfigurations)) recovery.healthy()
        runtime.keyboard.releaseHeld()
        if (runtime.keyboard.imagePicker === imagePicker) runtime.keyboard.imagePicker = null
        asks.paused(runtime)
    }

    override fun onStop() {
        super.onStop()
        if (recoveryMode) return
        away = true
        state.closeNow()
        runtime.usage.settle()
        runtime.widgets.homeStopped()
        runtime.screenStopped()
        BrowserPages.started(false)
    }

    private fun shortcut(keyCode: Int): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> if (runtime.terminals.active != null) runtime.terminals.deactivate() else return false
            // Android keeps Super+Space (the Assistant on a Pixel) and Super+Enter (Home) for itself.
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_SPACE -> state.toggle()
            KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_ENTER -> runtime.terminal(null, "Terminal")
            KeyEvent.KEYCODE_DPAD_DOWN ->
                if (state.pulled != null) {
                    state.closePull()
                } else {
                    state.openPull(runtime.panelOf(runtime.gestures.swipeDown) ?: return false)
                }
            KeyEvent.KEYCODE_F8 -> startActivity(Intent(this, dev.omalauncher.craka.AssistantActivity::class.java))
            KeyEvent.KEYCODE_A -> state.promptRequest = PromptRequest.Type
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> state.openWidgetPage(keyCode - KeyEvent.KEYCODE_0)
            else -> return false
        }
        return true
    }
}
