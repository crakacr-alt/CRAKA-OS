package dev.omalauncher.ui.home

import android.animation.ValueAnimator
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.craka.CrakaActivity
import dev.omalauncher.craka.CrakaText
import dev.omalauncher.ui.tile
import kotlinx.coroutines.delay
import kotlin.math.sin

internal val BorealisDockRoom = 55.dp
internal val BorealisMint = Color(0xFFA8F0D8)
private val DockInk = Color(0xFFE0EEFA)

@Composable
internal fun rememberBorealisMotion(enabled: Boolean): FloatState {
    val context = LocalContext.current
    val resources = LocalResources.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val phase = remember { mutableFloatStateOf(0f) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(enabled, resumed, power) {
        if (!enabled || !resumed || !ValueAnimator.areAnimatorsEnabled()) {
            phase.floatValue = 0f
            return@LaunchedEffect
        }
        val start = withFrameNanos { it }
        var previous = 0L
        var checkPowerAt = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (now - previous < 33_000_000L) continue
            if (now >= checkPowerAt) {
                checkPowerAt = now + 1_000_000_000L
                if (!ValueAnimator.areAnimatorsEnabled() || power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) {
                    phase.floatValue = 0f
                    delay(1_000)
                    continue
                }
            }
            previous = now
            phase.floatValue = (now - start) / 1e9f
        }
    }
    return phase
}

@Composable
internal fun BorealisAmbient(phase: FloatState) {
    Canvas(Modifier.fillMaxSize().drawWithCache {
        val glow = Brush.radialGradient(
            listOf(Color(0x197DEFD7), Color(0x0C47B7DC), Color.Transparent),
            center = Offset(size.width * .73f, size.height * .64f),
            radius = size.minDimension * .68f,
        )
        onDrawBehind {
            val time = phase.floatValue
            if (time > 0) {
                translate(left = sin(time * .39f) * size.width * .14f) {
                    drawRect(glow, alpha = .55f + sin(time * .47f) * .32f)
                }
            }
        }
    }) {}
}

private enum class DockItem(val label: Int) {
    Apps(R.string.craka_apps_short),
    Terminal(R.string.craka_terminal_short),
    Files(R.string.craka_files),
    Ai(R.string.craka_ai),
    Panel(R.string.craka_borealis_control),
}

@Composable
internal fun BorealisDock(runtime: Runtime, state: LauncherState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val animate = !runtime.aura.appearance.reducedMotion && ValueAnimator.areAnimatorsEnabled() && !power.isPowerSaveMode
    val entrance = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(animate) {
        if (animate) entrance.animateTo(1f, spring(dampingRatio = .84f, stiffness = 510f))
        else entrance.snapTo(1f)
    }
    Box(modifier.fillMaxWidth().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 465.dp).fillMaxWidth().height(51.dp)
                .graphicsLayer {
                    alpha = entrance.value.coerceIn(0f, 1f)
                    translationY = (1f - entrance.value) * 9.dp.toPx()
                }
                .tile().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockButton(DockItem.Apps, animate, Modifier.width(48.dp)) { state.open() }
            val pinned = runtime.widgets.shortcuts.items
            val recent = if (pinned.isEmpty()) recentApps(runtime, 8) else emptyList()
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (shortcut in pinned) key(shortcut.key) {
                    DockApp(runtime.shortcutLabel(shortcut), runtime.shortcutIcon(shortcut, false)) { runtime.open(shortcut) }
                }
                for (hit in recent) key(hit.key) {
                    DockApp(hit.label, hit.icons(runtime).first) { hit.open(runtime) }
                }
                DockButton(DockItem.Terminal, animate, Modifier.width(55.dp)) {
                    runtime.terminal(null, resources.getString(R.string.craka_terminal))
                }
                DockButton(DockItem.Files, animate, Modifier.width(48.dp)) { runtime.openFiles() }
            }
            for (item in listOf(DockItem.Ai, DockItem.Panel)) {
                DockButton(item, animate, Modifier.width(if (item == DockItem.Panel) 56.dp else 42.dp)) {
                    when (item) {
                        DockItem.Ai -> CrakaActivity.open(context, CrakaActivity.AI)
                        DockItem.Panel -> {
                            val name = runtime.aura.appearance.borealisPanel
                            if (name != null && runtime.widgets.panelInstance(name) != null) state.openPull(name)
                            else CrakaActivity.open(context, CrakaActivity.PACK)
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun DockApp(label: String, icon: ImageBitmap?, onClick: () -> Unit) {
    Column(
        Modifier.width(52.dp).height(45.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Image(icon, null, Modifier.size(25.dp))
        else CrakaText(label.take(2), color = BorealisMint, bold = true, maxLines = 1)
        CrakaText(label, color = DockInk, size = 10, maxLines = 1)
    }
}

@Composable
private fun DockButton(item: DockItem, animate: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .88f else 1f, spring(dampingRatio = .61f, stiffness = 660f), label = "Dock press")
    val color = if (item == DockItem.Apps || pressed) BorealisMint else DockInk
    Column(
        modifier.height(45.dp).clip(RoundedCornerShape(13.dp))
            .background(if (pressed) Color(0x286BD9C9) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.size(21.dp).graphicsLayer {
            if (animate) {
                scaleX = scale
                scaleY = scale
            }
        }) {
            val unit = size.width / 24f
            fun point(x: Int, y: Int) = Offset(x * unit, y * unit)
            fun line(x: Int, y: Int, x2: Int, y2: Int) {
                drawLine(color, point(x, y), point(x2, y2), unit * 1.65f, StrokeCap.Round)
            }
            fun frame(x: Int, y: Int, w: Int, h: Int) {
                drawRoundRect(color, point(x, y), Size(w * unit, h * unit), CornerRadius(2f * unit), style = Stroke(unit * 1.65f))
            }
            when (item) {
                DockItem.Apps -> {
                    frame(4, 4, 6, 6); frame(14, 4, 6, 6)
                    frame(4, 14, 6, 6); frame(14, 14, 6, 6)
                }
                DockItem.Terminal -> {
                    frame(3, 5, 18, 14)
                    line(7, 9, 10, 12); line(10, 12, 7, 15); line(12, 15, 17, 15)
                }
                DockItem.Files -> {
                    frame(3, 8, 18, 12)
                    line(3, 8, 3, 5); line(3, 5, 9, 5); line(9, 5, 12, 8)
                }
                DockItem.Ai -> {
                    line(12, 3, 14, 10); line(14, 10, 21, 12); line(21, 12, 14, 14); line(14, 14, 12, 21)
                    line(12, 21, 10, 14); line(10, 14, 3, 12); line(3, 12, 10, 10); line(10, 10, 12, 3)
                }
                DockItem.Panel -> {
                    line(4, 6, 20, 6); line(4, 12, 20, 12); line(4, 18, 20, 18)
                    for ((x, y) in listOf(8 to 6, 16 to 12, 10 to 18)) {
                        drawCircle(DockInk, radius = unit * 2.45f, center = point(x, y))
                        drawCircle(Color(0xFF182A3A), radius = unit * .93f, center = point(x, y))
                    }
                }
            }
        }
        val text = if (item == DockItem.Ai) "AI" else stringResource(item.label)
        CrakaText(text, color = color, size = 10, bold = true, maxLines = 1)
    }
}
