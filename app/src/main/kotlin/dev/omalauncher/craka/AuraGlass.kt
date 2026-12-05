package dev.omalauncher.craka

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BitmapFactory
import android.graphics.Canvas as BitmapCanvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.net.Uri
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.upgrade.writeAtomically
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class AuraMaterial(val label: Int) {
    Off(R.string.craka_aura_off),
    Liquid(R.string.craka_aura_liquid),
    Ice(R.string.craka_aura_ice),
    Rain(R.string.craka_aura_rain),
}

internal enum class WorkspaceSkin(@androidx.annotation.StringRes val label: Int) {
    Classic(R.string.craka_skin_classic),
    Borealis(R.string.craka_borealis_name),
}

internal data class AuraAppearance(
    val material: AuraMaterial = AuraMaterial.Liquid,
    val strength: Int = 70,
    val reducedMotion: Boolean = false,
    val useThemeBackdrop: Boolean = false,
    val skin: WorkspaceSkin = WorkspaceSkin.Classic,
    val useCustomBackdrop: Boolean = true,
    val borealisPanel: String? = null,
    val effects: AuraEffects = AuraEffects(),
) {
    val enabled get() = material != AuraMaterial.Off && effects.quality != AuraQuality.Off
    val terminalOpacity get() = if (enabled) .90f - strength * .004f else 1f
}

internal class AuraStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("craka-aura", Context.MODE_PRIVATE)
    private val file = File(app.filesDir, "craka-wallpaper.jpg")
    private val classicArtwork by lazy { readArtwork("craka/aura-wallpaper.webp") }
    private val borealisArtwork by lazy { readArtwork("craka/borealis/wallpaper.webp") }

    private fun readArtwork(asset: String): Bitmap? =
        runCatching { app.assets.open(asset).use { BitmapFactory.decodeStream(it) } }.getOrNull()
    var appearance by mutableStateOf(
        AuraAppearance(
            AuraMaterial.entries.firstOrNull { it.name == prefs.getString("material", null) } ?: AuraMaterial.Liquid,
            prefs.getInt("strength", 70).coerceIn(0, 100),
            prefs.getBoolean("reduced_motion", false),
            prefs.getBoolean("use_theme_backdrop", false),
            WorkspaceSkin.entries.firstOrNull { it.name == prefs.getString("workspace_skin", null) } ?: WorkspaceSkin.Classic,
            prefs.getBoolean("use_custom_backdrop", true),
            prefs.getString("borealis_panel", null),
            AuraEffects(
                quality = AuraQuality.entries.firstOrNull { it.name == prefs.getString("effect_quality", null) } ?: AuraQuality.Standard,
                aurora = prefs.getBoolean("effect_aurora", true),
                snow = prefs.getBoolean("effect_snow", true),
                particles = prefs.getBoolean("effect_particles", true),
                glow = prefs.getBoolean("effect_glow", true),
                motion = prefs.getInt("effect_motion", 50).coerceIn(0, 100),
            ),
        ),
    )
        private set
    var revision by mutableIntStateOf(0)
        private set
    val hasCustomPhoto get() = file.isFile
    val custom get() = appearance.useCustomBackdrop && hasCustomPhoto

    fun isBorealisArtwork(bitmap: Bitmap?) =
        appearance.skin == WorkspaceSkin.Borealis && bitmap != null && bitmap === borealisArtwork

    fun update(next: AuraAppearance) {
        appearance = next
        prefs.edit().putString("material", next.material.name)
            .putInt("strength", next.strength)
            .putBoolean("reduced_motion", next.reducedMotion)
            .putBoolean("use_theme_backdrop", next.useThemeBackdrop)
            .putString("workspace_skin", next.skin.name)
            .putBoolean("use_custom_backdrop", next.useCustomBackdrop)
            .putString("borealis_panel", next.borealisPanel)
            .putString("effect_quality", next.effects.quality.name)
            .putBoolean("effect_aurora", next.effects.aurora)
            .putBoolean("effect_snow", next.effects.snow)
            .putBoolean("effect_particles", next.effects.particles)
            .putBoolean("effect_glow", next.effects.glow)
            .putInt("effect_motion", next.effects.motion)
            .apply()
    }

    suspend fun import(uri: Uri) {
        withContext(Dispatchers.IO) {
            val bitmap = decode(ImageDecoder.createSource(app.contentResolver, uri))
            try {
                val out = ByteArrayOutputStream()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out))
                writeAtomically(file, out.toByteArray())
            } finally {
                bitmap.recycle()
            }
        }
        update(appearance.copy(useCustomBackdrop = true))
        revision++
    }

    suspend fun clear() {
        withContext(Dispatchers.IO) { check(!file.exists() || file.delete()) }
        revision++
    }

    suspend fun picture(themeFile: File?, useTheme: Boolean, useCustom: Boolean, skin: WorkspaceSkin): Bitmap =
        withContext(Dispatchers.IO) {
            val sources = listOfNotNull(file.takeIf { useCustom && it.isFile }, themeFile?.takeIf { useTheme && it.isFile })
            sources.firstNotNullOfOrNull { source ->
                runCatching { decode(ImageDecoder.createSource(source)) }.getOrNull()
            } ?: (if (skin == WorkspaceSkin.Borealis) borealisArtwork else classicArtwork) ?: AuraSample.image
        }

    private fun decode(source: ImageDecoder.Source): Bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val width = info.size.width
        val height = info.size.height
        val scale = minOf(1f, 1600f / max(width, height))
        decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
}


@Composable
internal fun auraWallpaper(runtime: Runtime): Bitmap? {
    val aura = runtime.aura
    val themeFile = runtime.themes.background
    val appearance = aura.appearance
    val useTheme = appearance.useThemeBackdrop
    val useCustom = appearance.useCustomBackdrop
    val skin = appearance.skin
    val source by produceState<Bitmap?>(null, aura, aura.revision, themeFile, useTheme, useCustom, skin) {
        value = aura.picture(themeFile, useTheme, useCustom, skin)
    }
    return source ?: if (useTheme) runtime.themes.wallpaper?.asAndroidBitmap() else AuraSample.image
}

@Composable
internal fun AuraSurface(
    appearance: AuraAppearance,
    wallpaper: Bitmap?,
    modifier: Modifier = Modifier,
    tint: Color = Backdrop,
    shade: Float = .28f,
    interactive: Boolean = false,
    borealis: Boolean = false,
    frame: State<AuraFrame>? = null,
) {
    val photo = wallpaper ?: AuraSample.image
    val effectiveFrame = frame ?: rememberAuraFrame(appearance.effects, visible = appearance.enabled, animate = false)
    val ripple = remember { Animatable(1f) }
    var center by remember { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val canTouch = Build.VERSION.SDK_INT >= 33 && interactive && appearance.enabled && !appearance.reducedMotion
    val touch = if (canTouch) Modifier.pointerInput(power) {
        detectTapGestures { point ->
            if (effectiveFrame.value.quality == AuraQuality.Off || !ValueAnimator.areAnimatorsEnabled() ||
                power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return@detectTapGestures
            center = Offset(point.x / size.width, point.y / size.height)
            scope.launch {
                ripple.snapTo(0f)
                ripple.animateTo(1f, tween(650))
            }
        }
    } else Modifier
    Canvas(
        modifier.then(touch).drawWithCache {
            val bitmap = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val crop = auraCrop(photo, size.width.toInt(), size.height.toInt(), .5f, borealis)
            val sx = size.width / crop.width().coerceAtLeast(1)
            val sy = size.height / crop.height().coerceAtLeast(1)
            val map = Matrix().apply {
                setScale(sx, sy)
                postTranslate(-crop.left * sx, -crop.top * sy)
            }
            bitmap.setLocalMatrix(map)
            val original = ShaderBrush(bitmap)
            val lens = if (Build.VERSION.SDK_INT >= 33 && appearance.enabled) AuraLens.create(bitmap) else null
            val scene = if (borealis && Build.VERSION.SDK_INT >= 33) BorealisScene.create(photo) else null
            if (Build.VERSION.SDK_INT >= 33) scene?.shader?.setLocalMatrix(map)
            onDrawBehind {
                if (size.width < 1f || size.height < 1f) return@onDrawBehind
                val current = effectiveFrame.value
                if (Build.VERSION.SDK_INT >= 33 && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                    val live = scene?.takeIf { current.time > 0f }
                    live?.update(appearance.effects, current)
                    if (lens != null && current.quality != AuraQuality.Off) {
                        lens.setWallpaper(live?.shader ?: bitmap)
                        lens.update(size.width, size.height, appearance, center, if (canTouch) ripple.value else 1f, current)
                        drawRect(lens.brush)
                    } else {
                        drawRect(live?.brush ?: original)
                    }
                } else {
                    drawRect(original)
                }
                if (shade > 0) drawRect(tint.copy(alpha = shade))
            }
        },
    ) {}
}

@RequiresApi(33)
internal class AuraLens(private val shader: RuntimeShader) {
    val brush = ShaderBrush(shader)

    fun setWallpaper(input: Shader) {
        shader.setInputShader("wallpaper", input)
    }

    fun update(width: Float, height: Float, appearance: AuraAppearance, touch: Offset, phase: Float, frame: AuraFrame) {
        shader.setFloatUniform("extent", width, height)
        shader.setFloatUniform("amount", appearance.strength / 100f * if (frame.quality == AuraQuality.Minimal) .55f else 1f)
        shader.setFloatUniform("material", appearance.material.ordinal.toFloat())
        shader.setFloatUniform("contact", touch.x, touch.y)
        shader.setFloatUniform("phase", phase)
        shader.setFloatUniform("drift", frame.time)
        shader.setFloatUniform("glow", if (appearance.effects.glow) frame.quality.light else 0f)
        shader.setFloatUniform("dispersionEnabled", if (frame.quality == AuraQuality.Enhanced) 1f else 0f)
    }

    companion object {
        fun create(input: BitmapShader): AuraLens? = runCatching {
            AuraLens(RuntimeShader(OPTICS).apply { setInputShader("wallpaper", input) })
        }.getOrNull()
    }
}

internal object AuraSample {
    val image by lazy {
        val width = 720
        val height = 500
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = BitmapCanvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(0xff10152d.toInt(), 0xff244d77.toInt(), 0xff3e3467.toInt(), 0xff124759.toInt()),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        paint.strokeWidth = 3f
        for (x in -360..900 step 38) {
            paint.color = 0xffa4daef.toInt()
            paint.alpha = if (x % 3 == 0) 105 else 50
            canvas.drawLine(x.toFloat(), height.toFloat(), x + 245f, 0f, paint)
        }
        for (y in 84..500 step 38) {
            paint.color = 0x527fb9ef
            canvas.drawLine(0f, y.toFloat(), width.toFloat(), y - 100f, paint)
        }
        bitmap
    }
}

private const val OPTICS = """
uniform shader wallpaper;
uniform float2 extent;
uniform float amount;
uniform float material;
uniform float2 contact;
uniform float phase;
uniform float drift;
uniform float glow;
uniform float dispersionEnabled;

float hash(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
half4 main(float2 p) {
    float2 uv = p / extent;
    float2 n = uv * 2.0 - 1.0;
    float shortest = min(extent.x, extent.y);
    float radius = min(shortest * .30, 30.0);
    float2 center = p - extent * .5;
    float2 inset = abs(center) - (extent * .5 - radius);
    float2 corner = max(inset, float2(0.0));
    float edgeDist = radius - length(corner) - min(0.0, max(inset.x, inset.y));
    float edgeWidth = clamp(shortest * .18, 8.0, 32.0);
    float edge = 1.0 - smoothstep(0.0, edgeWidth, edgeDist);
    float2 normal = length(corner) > .01 ? normalize(corner)
        : (inset.x > inset.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    normal *= sign(center);
    float2 ray = n * 2.0 + normal * edge * edgeWidth * .28;
    float frost = 0.0;
    if (material == 2.0) {
        float2 facets = float2(uv.x * 17.0 + uv.y * 6.0, uv.y * 19.0 - uv.x * 7.0);
        float2 local = fract(facets) - .5;
        float gain = hash(floor(facets)) * .7 + .3;
        float nearEdge = smoothstep(.32, .50, max(abs(local.x), abs(local.y)));
        ray += (floor(facets) + local * .4) * .17 + local * 17.0 * gain * (edge + .3);
        frost = nearEdge * gain * edge;
    }
    if (material == 3.0) {
        float2 grid = uv * float2(13.0, 10.0);
        float2 cell = floor(grid);
        float seed = hash(cell);
        float2 lens = fract(grid) - float2(.28 + .42 * seed, .28 + .38 * hash(cell + 7.0));
        float distance = length(lens * float2(1.0, .66));
        float radius = .11 + .16 * seed;
        float drop = 1.0 - smoothstep(radius * .58, radius, distance);
        ray += 48.0 * lens * drop;
        frost = drop * smoothstep(.02, .10, -lens.y) * .5;
    }
    float2 fromTouch = (uv - contact) * float2(extent.x / max(extent.y, 1.0), 1.0);
    float dist = length(fromTouch);
    float wave = exp(-24.0 * abs(dist - phase * .78)) * (1.0 - phase);
    ray += fromTouch / max(dist, .01) * wave * 18.0;
    float2 refracted = p - ray * amount * clamp(shortest / 180.0, .32, 1.35);
    half3 color = wallpaper.eval(refracted).rgb;
    if (dispersionEnabled > 0.0 && amount > 0.0) {
        float2 spread = ray * amount * .065;
        color.r = wallpaper.eval(refracted + spread).r;
        color.b = wallpaper.eval(refracted - spread).b;
    }
    float facing = .35 + .65 * max(0.0, dot(normal, float2(-.45, -.89)));
    half shine = half(amount * (frost * .25 + wave * .19));
    float luminance = dot(float3(color), float3(.21, .72, .07));
    float bright = smoothstep(.10, .45, luminance);
    float glint = drift > 0.0 ? .045 + .04 * sin(drift * .85 + uv.x * 5.0 + uv.y * 3.0) : 0.0;
    float rim = glow * (pow(edge, 4.0) * facing * (.08 + bright * .28) + edge * edge * glint * (.25 + bright));
    half3 light = mix(half3(.52, .68, .84), color, half(.54));
    return half4(clamp(color + half3(.53, .73, .92) * shine + light * half(rim), half3(0.0), half3(1.0)), 1.0);
}
"""

@Composable
internal fun AuraStudio(runtime: Runtime) {
    val store = runtime.aura
    val appearance = store.appearance
    val picture = auraWallpaper(runtime)
    val effects = appearance.effects
    val borealis = store.isBorealisArtwork(picture)
    val previewFrame = rememberAuraFrame(effects, visible = true, animate = borealis && !appearance.reducedMotion)
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun editImage(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
            }
        }
    }

    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) editImage { store.import(uri) }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(192.dp).clip(RoundedCornerShape(18.dp))) {
            AuraSurface(appearance, picture, Modifier.fillMaxSize(), shade = .30f, interactive = true,
                borealis = borealis, frame = previewFrame)
            Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                CrakaText(stringResource(R.string.craka_aura_preview), bold = true, size = 17)
                CrakaText("craka@arch ~ $", color = Mint, mono = true)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            for (skin in WorkspaceSkin.entries) {
                Action(stringResource(skin.label), Modifier.weight(1f), highlight = skin == appearance.skin) {
                    editImage {
                        when (skin) {
                            WorkspaceSkin.Borealis -> runtime.themes.useBorealis()
                            WorkspaceSkin.Classic -> runtime.themes.leaveBorealis()
                        }
                        store.update(appearance.copy(skin = skin, useThemeBackdrop = false, useCustomBackdrop = false))
                    }
                }
            }
        }
        for (row in AuraMaterial.entries.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { material ->
                    Action(stringResource(material.label), Modifier.weight(1f), highlight = material == appearance.material) {
                        store.update(appearance.copy(material = material))
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT < 33) CrakaText(stringResource(R.string.craka_aura_fallback), color = Muted)
        CrakaText(stringResource(R.string.aura_refraction, appearance.strength), bold = true)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Action(stringResource(R.string.craka_aura_less), Modifier.weight(1f), enabled = appearance.strength > 0) {
                store.update(appearance.copy(strength = (appearance.strength - 10).coerceAtLeast(0)))
            }
            Action(stringResource(R.string.craka_aura_more), Modifier.weight(1f), enabled = appearance.strength < 100) {
                store.update(appearance.copy(strength = (appearance.strength + 10).coerceAtMost(100)))
            }
        }
        Action(
            stringResource(if (appearance.reducedMotion) R.string.craka_aura_motion_off else R.string.craka_aura_motion_on),
            Modifier.fillMaxWidth(), highlight = appearance.reducedMotion,
        ) { store.update(appearance.copy(reducedMotion = !appearance.reducedMotion)) }

        CrakaText(stringResource(R.string.aura_quality), bold = true)
        for (row in AuraQuality.entries.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for (quality in row) {
                    Action(stringResource(quality.label), Modifier.weight(1f).semantics { selected = effects.quality == quality },
                        highlight = effects.quality == quality) {
                        store.update(appearance.copy(effects = effects.copy(quality = quality)))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Action(stringResource(R.string.aura_aurora), Modifier.weight(1f).semantics { selected = effects.aurora }, highlight = effects.aurora) {
                store.update(appearance.copy(effects = effects.copy(aurora = !effects.aurora)))
            }
            Action(stringResource(R.string.aura_snow), Modifier.weight(1f).semantics { selected = effects.snow }, highlight = effects.snow) {
                store.update(appearance.copy(effects = effects.copy(snow = !effects.snow)))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Action(stringResource(R.string.aura_particles), Modifier.weight(1f).semantics { selected = effects.particles }, highlight = effects.particles) {
                store.update(appearance.copy(effects = effects.copy(particles = !effects.particles)))
            }
            Action(stringResource(R.string.aura_glow), Modifier.weight(1f).semantics { selected = effects.glow }, highlight = effects.glow) {
                store.update(appearance.copy(effects = effects.copy(glow = !effects.glow)))
            }
        }
        CrakaText(stringResource(R.string.aura_motion_intensity, effects.motion), bold = true)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Action(stringResource(R.string.craka_aura_less), Modifier.weight(1f), enabled = effects.motion > 0) {
                store.update(appearance.copy(effects = effects.copy(motion = (effects.motion - 10).coerceAtLeast(0))))
            }
            Action(stringResource(R.string.craka_aura_more), Modifier.weight(1f), enabled = effects.motion < 100) {
                store.update(appearance.copy(effects = effects.copy(motion = (effects.motion + 10).coerceAtMost(100))))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Action(stringResource(R.string.craka_aura_pick_photo), Modifier.weight(1f), enabled = !busy) { photo.launch("image/*") }
            if (store.custom) {
                Action(stringResource(R.string.craka_aura_clear_photo), Modifier.weight(1f), enabled = !busy) {
                    editImage { store.clear() }
                }
            } else {
                Action(
                    stringResource(if (appearance.useThemeBackdrop) R.string.craka_aura_craka_photo else R.string.craka_aura_theme_photo),
                    Modifier.weight(1f), enabled = !busy,
                ) { store.update(appearance.copy(useThemeBackdrop = !appearance.useThemeBackdrop)) }
            }
        }
        if (!store.custom && store.hasCustomPhoto) {
            Action(stringResource(R.string.craka_borealis_restore_photo), Modifier.fillMaxWidth()) {
                store.update(appearance.copy(useCustomBackdrop = true))
            }
        }
        if (error) CrakaText(resources.getString(R.string.craka_aura_photo_error), color = Pink)
    }
}
