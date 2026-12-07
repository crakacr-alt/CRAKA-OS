package dev.omalauncher.craka

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import dev.omalauncher.Runtime
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireLayoutCoordinates

internal data class WorkspaceGlass(
    val appearance: AuraAppearance,
    val wallpaper: Bitmap,
    val offset: () -> Float,
    val borealis: Boolean,
    val frame: State<AuraFrame>,
)

internal val LocalWorkspaceGlass = staticCompositionLocalOf<WorkspaceGlass?> { null }

internal val CliDesktopBackground = Color(0xFF071017)
internal fun cliGlassAlpha(strength: Int, control: Boolean): Float =
    if (control) .18f + (100 - strength.coerceIn(0, 100)) * .0015f
    else .64f + (100 - strength.coerceIn(0, 100)) * .002f

@Composable
internal fun Modifier.cliChrome(focused: Boolean = false, control: Boolean = false, optical: Boolean = true): Modifier {
    val glass = LocalWorkspaceGlass.current
    val shape = RoundedCornerShape(if (control) 3.dp else 5.dp)
    val tint = CliSurface.copy(alpha = if (glass != null) cliGlassAlpha(glass.appearance.strength, control) else if (control) .35f else 1f)
    val surface = if (glass != null && !control && optical) Modifier.workspaceLens(glass, tint) else Modifier.background(tint)
    return clip(shape).then(surface).border(1.dp, if (focused) CliCyan else CliCyan.copy(alpha = if (control) .32f else .62f), shape)
}

@Composable
internal fun CliGlassHost(runtime: Runtime, enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val appearance = runtime.aura.appearance
    val wallpaper = if (appearance.enabled) auraWallpaper(runtime) else null
    val borealis = runtime.aura.isBorealisArtwork(wallpaper)
    val offset = remember { { .5f } }
    val frame = rememberAuraFrame(appearance.effects, visible = wallpaper != null, animate = false)
    val glass = if (wallpaper != null) WorkspaceGlass(appearance, wallpaper, offset, borealis, frame) else null
    Box(Modifier.fillMaxSize().background(CliDesktopBackground)) {
        if (wallpaper != null) {
            AuraBackdrop(wallpaper, borealis, appearance.effects, frame, offset, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(CliDesktopBackground.copy(alpha = .38f)))
        }
        CompositionLocalProvider(LocalWorkspaceGlass provides glass) { content() }
    }
}

internal fun Modifier.workspaceLens(glass: WorkspaceGlass, tint: Color): Modifier = then(WorkspaceLensElement(glass, tint))

private data class WorkspaceLensElement(val glass: WorkspaceGlass, val tint: Color) : ModifierNodeElement<WorkspaceLensNode>() {
    override fun create() = WorkspaceLensNode(glass, tint)

    override fun update(node: WorkspaceLensNode) {
        node.glass = glass
        node.tint = tint
        node.invalidateDraw()
    }
}

private class WorkspaceLensNode(var glass: WorkspaceGlass, var tint: Color) : Modifier.Node(),
    DrawModifierNode, GlobalPositionAwareModifierNode {
    private var image: Bitmap? = null
    private lateinit var input: BitmapShader
    private lateinit var original: ShaderBrush
    private var lens: AuraLens? = null
    private var scene: BorealisScene? = null
    private var lensAttempted = false
    private var sceneAttempted = false
    private var borealis = false
    private val map = Matrix()
    private val shaderMap = Matrix()
    private val rootToLocal = Matrix()
    private val anchor = FloatArray(6)
    private val local = floatArrayOf(0f, 0f, 64f, 0f, 0f, 64f)

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = invalidateDraw()

    override fun ContentDrawScope.draw() {
        val coords = requireLayoutCoordinates()
        val screen = coords.findRootCoordinates().size
        if (screen.width > 0 && screen.height > 0 && size.width >= 1 && size.height >= 1) {
            val bitmap = glass.wallpaper
            val newImage = image !== bitmap || borealis != glass.borealis
            if (newImage) {
                image = bitmap
                borealis = glass.borealis
                input = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                original = ShaderBrush(input)
                lens = null
                scene = null
                lensAttempted = false
                sceneAttempted = false
            }
            val crop = auraCrop(bitmap, screen.width, screen.height, glass.offset(), borealis)
            val sx = screen.width.toFloat() / crop.width().coerceAtLeast(1)
            val sy = screen.height.toFloat() / crop.height().coerceAtLeast(1)
            val origin = coords.localToRoot(Offset.Zero)
            val right = coords.localToRoot(Offset(64f, 0f))
            val bottom = coords.localToRoot(Offset(0f, 64f))
            anchor[0] = origin.x
            anchor[1] = origin.y
            anchor[2] = right.x
            anchor[3] = right.y
            anchor[4] = bottom.x
            anchor[5] = bottom.y
            if (rootToLocal.setPolyToPoly(anchor, 0, local, 0, 3)) {
                map.setScale(sx, sy)
                map.postTranslate(-crop.left * sx, -crop.top * sy)
                map.postConcat(rootToLocal)
                val frame = glass.frame.value
                val active = Build.VERSION.SDK_INT >= 33 && frame.quality != AuraQuality.Off && drawContext.canvas.nativeCanvas.isHardwareAccelerated
                if (active && Build.VERSION.SDK_INT >= 33 && !lensAttempted) {
                    lensAttempted = true
                    lens = AuraLens.create(input)
                }
                val newScene = active && Build.VERSION.SDK_INT >= 33 && borealis && frame.time > 0f && !sceneAttempted && lens != null
                if (newScene && Build.VERSION.SDK_INT >= 33) {
                    sceneAttempted = true
                    scene = BorealisScene.create(bitmap)
                }
                val optic = lens
                if (newImage || newScene || map != shaderMap) {
                    shaderMap.set(map)
                    input.setLocalMatrix(map)
                    if (Build.VERSION.SDK_INT >= 33) scene?.shader?.setLocalMatrix(map)
                }
                if (Build.VERSION.SDK_INT >= 33 && active && optic != null) {
                    val live = scene?.takeIf { frame.time > 0f }
                    live?.update(glass.appearance.effects, frame)
                    optic.setWallpaper(live?.shader ?: input)
                    optic.update(size.width, size.height, glass.appearance, Offset.Zero, 1f, frame)
                    drawRect(optic.brush)
                } else {
                    drawRect(original)
                }
            }
        }
        drawRect(tint)
        drawContent()
    }
}
