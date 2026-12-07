package dev.omalauncher.craka

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.ui.wallpaperCrop
import kotlinx.coroutines.delay

internal enum class AuraQuality(@StringRes val label: Int, val framesPerSecond: Int, val light: Float) {
    Off(R.string.craka_aura_off, 0, 0f),
    Minimal(R.string.aura_quality_minimal, 12, .48f),
    Standard(R.string.aura_quality_standard, 20, .76f),
    Enhanced(R.string.aura_quality_enhanced, 30, 1f),
}

internal data class AuraEffects(
    val quality: AuraQuality = AuraQuality.Standard,
    val aurora: Boolean = true,
    val snow: Boolean = true,
    val particles: Boolean = true,
    val glow: Boolean = true,
    val motion: Int = 50,
) {
    fun animates(quality: AuraQuality) = motion > 0 && quality != AuraQuality.Off &&
        (aurora || glow || quality >= AuraQuality.Standard && (snow || particles))
}

internal data class AuraFrame(val quality: AuraQuality, val time: Float = 0f)

internal fun auraWorkspaceEnabled(enabled: Boolean, cli: Boolean): Boolean = enabled && !cli

internal fun effectiveAuraQuality(
    selected: AuraQuality,
    powerSave: Boolean,
    thermal: Int,
    batteryPercent: Int,
    lowRam: Boolean,
): AuraQuality = when {
    powerSave || thermal >= PowerManager.THERMAL_STATUS_MODERATE || batteryPercent in 0..15 -> AuraQuality.Off
    lowRam || thermal >= PowerManager.THERMAL_STATUS_LIGHT || batteryPercent in 16..25 -> minOf(selected, AuraQuality.Minimal)
    else -> selected
}

@Composable
internal fun rememberAuraFrame(
    effects: AuraEffects,
    visible: Boolean,
    animate: Boolean,
): State<AuraFrame> {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val battery = remember(context) { context.getSystemService(BatteryManager::class.java) }
    val memory = remember(context) { context.getSystemService(ActivityManager::class.java) }
    val frame = remember { mutableStateOf(AuraFrame(AuraQuality.Off)) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(effects, visible, animate, resumed, power, battery, memory) {
        if (!visible || !resumed || Build.VERSION.SDK_INT < 33 || effects.quality == AuraQuality.Off) {
            frame.value = AuraFrame(AuraQuality.Off)
            return@LaunchedEffect
        }
        var time = frame.value.time
        var previousFrame = 0L
        var checkAt = 0L
        var quality = effects.quality
        var motion = false
        val memoryInfo = ActivityManager.MemoryInfo()
        while (true) {
            val now = SystemClock.elapsedRealtime()
            if (now >= checkAt) {
                checkAt = now + 1_000L
                memory.getMemoryInfo(memoryInfo)
                quality = effectiveAuraQuality(effects.quality, power.isPowerSaveMode, power.currentThermalStatus,
                    battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY), memory.isLowRamDevice || memoryInfo.lowMemory)
                motion = animate && ValueAnimator.areAnimatorsEnabled() && effects.animates(quality)
            }
            if (motion) {
                val tick = withFrameNanos { it }
                if (previousFrame != 0L) time += ((tick - previousFrame) / 1e9f) * (effects.motion / 50f)
                previousFrame = tick
                frame.value = AuraFrame(quality, time.coerceAtLeast(.001f))
                delay((1000.0 / quality.framesPerSecond).toLong() + 1L)
            } else {
                previousFrame = 0L
                frame.value = AuraFrame(quality)
                delay(1_000L)
            }
        }
    }
    return frame
}

internal fun auraCrop(bitmap: Bitmap, w: Int, h: Int, offset: Float, borealis: Boolean) =
    wallpaperCrop(bitmap.width, bitmap.height, w, h, offset, if (borealis && w > h) .65f else .5f)

@Composable
internal fun AuraBackdrop(
    wallpaper: Bitmap,
    borealis: Boolean,
    effects: AuraEffects,
    frame: State<AuraFrame>,
    offset: () -> Float,
    modifier: Modifier,
) {
    Canvas(modifier.drawWithCache {
        val bitmap = BitmapShader(wallpaper, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val original = ShaderBrush(bitmap)
        val scene = if (borealis && Build.VERSION.SDK_INT >= 33) BorealisScene.create(wallpaper) else null
        val map = Matrix()
        val lastMap = Matrix()
        onDrawBehind {
            if (size.width < 1f || size.height < 1f) return@onDrawBehind
            val crop = auraCrop(wallpaper, size.width.toInt(), size.height.toInt(), offset(), borealis)
            val sx = size.width / crop.width().coerceAtLeast(1)
            val sy = size.height / crop.height().coerceAtLeast(1)
            map.setScale(sx, sy)
            map.postTranslate(-crop.left * sx, -crop.top * sy)
            if (map != lastMap) {
                lastMap.set(map)
                bitmap.setLocalMatrix(map)
                if (Build.VERSION.SDK_INT >= 33) scene?.shader?.setLocalMatrix(map)
            }
            val current = frame.value
            if (Build.VERSION.SDK_INT >= 33 && scene != null && current.time > 0f &&
                drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                scene.update(effects, current)
                drawRect(scene.brush)
            } else {
                drawRect(original)
            }
        }
    }) {}
}

@RequiresApi(33)
internal class BorealisScene private constructor(val shader: RuntimeShader) {
    val brush = ShaderBrush(shader)

    fun update(effects: AuraEffects, frame: AuraFrame) {
        val detailed = frame.quality >= AuraQuality.Standard
        shader.setFloatUniform("time", frame.time)
        shader.setFloatUniform("movement", .35f + .65f * effects.motion / 100f)
        shader.setFloatUniform("aurora", if (effects.aurora) frame.quality.light else 0f)
        shader.setFloatUniform("glow", if (effects.glow) frame.quality.light else 0f)
        shader.setFloatUniform("snow", if (detailed && effects.snow) frame.quality.light else 0f)
        shader.setFloatUniform("particles", if (detailed && effects.particles) frame.quality.light else 0f)
    }

    companion object {
        fun create(bitmap: Bitmap): BorealisScene? = runCatching {
            BorealisScene(RuntimeShader(BOREALIS_SCENE).apply {
                setInputShader("art", BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
                setFloatUniform("extent", bitmap.width.toFloat(), bitmap.height.toFloat())
            })
        }.getOrNull()
    }
}

private const val BOREALIS_SCENE = """
uniform shader art;
uniform float2 extent;
uniform float time;
uniform float movement;
uniform float aurora;
uniform float glow;
uniform float snow;
uniform float particles;

float grain(float2 cell) {
    return fract(sin(dot(cell, float2(127.1, 311.7))) * 43758.5453);
}

float flakes(float2 uv, float density, float speed) {
    float2 drift = float2(.012 * sin(time * .62 + uv.y * 7.0) + time * .004, time * speed);
    float2 grid = (uv - drift) * float2(density, density * 1.5);
    float2 cell = floor(grid);
    float seed = grain(cell);
    float2 spot = float2(.24 + .48 * seed, .24 + .48 * grain(cell + float2(15.0)));
    float distance = length(fract(grid) - spot);
    return (1.0 - smoothstep(.033, .097, distance)) * step(.72, seed);
}

half4 main(float2 p) {
    float2 uv = clamp(p / extent, float2(0.0), float2(1.0));
    float water = smoothstep(.663, .699, uv.y);
    float ribbonY = .57 - .35 * pow(uv.x, 1.47);
    float ribbon = 1.0 - smoothstep(.021, .084, abs(uv.y - ribbonY));
    float wind = sin(uv.x * 13.0 - time * .43) * .007 + sin(uv.x * 25.0 + time * .28) * .003;
    float waterWave = sin(uv.y * 160.0 - time * 1.05) * sin(uv.x * 12.0 + time * .47);
    float2 sampleAt = uv + movement * float2(water * aurora * waterWave * .006, ribbon * aurora * wind);
    half3 base = art.eval(sampleAt * extent).rgb;
    float light = smoothstep(.03, .38, max(0.0, float(base.g - base.b) + .09));
    float pulse = .38 + .29 * sin(uv.x * 8.0 - time * .53) + .16 * sin(uv.x * 21.0 + time * .31);
    float shimmer = aurora * (ribbon * light * pulse * .14 + water * light * (.73 + .27 * waterWave) * .05);
    float mistBand = 1.0 - smoothstep(.002, .033, abs(uv.y - .646 - .008 * sin(uv.x * 8.0 - time * .14)));
    float mist = glow * mistBand * (.6 + .4 * sin(uv.x * 12.0 - time * .21)) * .026;
    float halo = glow * (.7 * ribbon + water * .45) * light * .046;
    float flecks = 0.0;
    if (snow > 0.0) flecks += flakes(uv, 24.0, .018) * snow * .24;
    if (particles > 0.0) flecks += flakes(uv + .31, 43.0, .008) * particles * .10;
    half3 color = base + half3(.28, 1.0, .82) * half(shimmer + halo)
        + half3(.44, .75, .93) * half(mist + flecks);
    return half4(clamp(color, half3(0.0), half3(1.0)), 1.0);
}
"""
