package dev.omalauncher.craka

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.PowerManager
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import dev.omalauncher.voice.MouthShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.produceIn
import kotlin.math.roundToInt

internal enum class CharacterQuality(val maxSide: Int, val minFrameMs: Long, val cacheBytes: Int) {
    Static(768, Long.MAX_VALUE, 4 * 1024 * 1024),
    Reduced(512, 67, 4 * 1024 * 1024),
    Full(1024, 16, 16 * 1024 * 1024),
}

@Composable
internal fun companionResumed(): Boolean {
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    return resumed
}

@Composable
internal fun companionQuality(animate: Boolean, compact: Boolean): CharacterQuality {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val resumed = companionResumed()
    val memory = remember(context) { context.getSystemService(ActivityManager::class.java) }
    val battery = remember(context) { context.getSystemService(android.os.BatteryManager::class.java) }
    val quality by produceState(CharacterQuality.Static, animate, compact, resumed, power, memory, battery) {
        value = CharacterQuality.Static
        if (!animate || !resumed) return@produceState
        val info = ActivityManager.MemoryInfo()
        while (true) {
            val heat = power.currentThermalStatus
            memory.getMemoryInfo(info)
            val batteryPercent = battery.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            value = when {
                !ValueAnimator.areAnimatorsEnabled() || power.isPowerSaveMode ||
                    heat >= PowerManager.THERMAL_STATUS_MODERATE || batteryPercent in 0..15 || info.lowMemory -> CharacterQuality.Static
                compact || memory.isLowRamDevice || heat >= PowerManager.THERMAL_STATUS_LIGHT || batteryPercent in 16..25 -> CharacterQuality.Reduced
                else -> CharacterQuality.Full
            }
            delay(1000)
        }
    }
    return quality
}

internal fun validateCharacterFrame(bytes: ByteArray, path: String, width: Int, height: Int) {
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        require(info.mimeType == if (path.endsWith(".png")) "image/png" else "image/webp")
        require(!info.isAnimated && info.size.width == width && info.size.height == height)
        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
        decoder.setTargetSampleSize(4)
    }.recycle()
}

internal fun decodeFrame(zip: ZipFile, path: String, character: LayeredCharacter, maxSide: Int): Bitmap {
    val bytes = zip.readEntry(path, CharacterAssetLimit)
    val region = character.region(path)
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        require(!info.isAnimated && info.size.width == region.width && info.size.height == region.height)
        val scale = maxSide.toFloat() / maxOf(character.width, character.height)
        if (scale < 1f) decoder.setTargetSize(
            (region.width * scale).roundToInt().coerceAtLeast(1),
            (region.height * scale).roundToInt().coerceAtLeast(1),
        )
        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE)
    }
}

internal fun layeredCharacterPoster(context: Context, pose: CharacterPose): Bitmap? =
    characterPack(context).open()?.use { zip ->
        val manifest = zip.manifest()
        if (manifest.getInt("schema_version") != 2) return null
        val character = parseLayeredCharacter(manifest)
        val layers = character.tracks(pose.layeredStates).toSortedMap()
        val scale = minOf(1f, 192f / maxOf(character.width, character.height))
        val width = (character.width * scale).roundToInt().coerceAtLeast(1)
        val height = (character.height * scale).roundToInt().coerceAtLeast(1)
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = android.graphics.Canvas(bitmap)
            for (track in layers.values) {
                val path = track.frames.first()
                val rg = character.region(path)
                val layer = decodeFrame(zip, path, character, 192)
                val rect = android.graphics.RectF(rg.x * scale, rg.y * scale,
                    (rg.x + rg.width) * scale, (rg.y + rg.height) * scale)
                canvas.drawBitmap(layer, null, rect, null)
                layer.recycle()
            }
        }
    }

private data class CharacterInputs(val pose: CharacterPose, val mouth: MouthShape?, val exactState: String?, val replay: Int)
private data class PaintedLayer(val asset: String, val image: ImageBitmap)
private data class LayerBlend(val previous: PaintedLayer?, val began: Long, val duration: Int)
private data class DrawLayer(val current: PaintedLayer?, val previous: PaintedLayer?, val alpha: Float)
private data class TrackClock(val track: CharacterTrack, val began: Long)

@Composable
internal fun LayeredCharacterArt(
    character: LayeredCharacter,
    pose: CharacterPose,
    mouth: MouthShape?,
    quality: CharacterQuality,
    modifier: Modifier,
    exactState: String? = null,
    replay: Int = 0,
) {
    val context = LocalContext.current
    val current = rememberUpdatedState(CharacterInputs(pose, mouth.takeUnless { quality == CharacterQuality.Static }, exactState, replay))
    var sizePx by remember { mutableIntStateOf(0) }
    val decodeSize = minOf(quality.maxSide, sizePx)
    val cache = remember(context, decodeSize, quality) {
        object : LruCache<String, ImageBitmap>(quality.cacheBytes) {
            override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
        }
    }
    val frames = produceState(emptyList<DrawLayer>(), context, character, quality, decodeSize) {
        if (decodeSize == 0) return@produceState
        try {
            coroutineScope {
                val events = snapshotFlow { current.value }.buffer(Channel.CONFLATED).produceIn(this)
                try {
                    withContext(Dispatchers.IO) {
                        characterPack(context).open()?.use { zip ->
                            var input = events.receive()
                            var previousSelection: Triple<CharacterPose, String?, Int>? = null
                            var tracks = emptyMap<CharacterZone, TrackClock>()
                            var shown = emptyMap<CharacterZone, PaintedLayer>()
                            val fades = mutableMapOf<CharacterZone, LayerBlend>()
                            while (true) {
                                val now = SystemClock.uptimeMillis()
                                val selection = Triple(input.pose, input.exactState, input.replay)
                                if (selection != previousSelection) {
                                    val desired = input.exactState?.let { character.states[it] } ?: character.tracks(input.pose.layeredStates)
                                    val replayOneShot = previousSelection?.third != input.replay && previousSelection?.first == input.pose
                                    previousSelection = selection
                                    for (zone in CharacterZone.entries) {
                                        if (desired[zone] == tracks[zone]?.track) continue
                                        val ms = if (zone == CharacterZone.Mouth || quality == CharacterQuality.Static) 0
                                            else character.blendMs[zone] ?: 120
                                        if (ms > 0) fades[zone] = LayerBlend(shown[zone], now, ms)
                                        else fades.remove(zone)
                                    }
                                    tracks = desired.mapValues { (zone, track) ->
                                        tracks[zone]?.takeIf { it.track == track && !(replayOneShot && !track.loop) } ?: TrackClock(track, now)
                                    }
                                }
                                val paths = tracks.mapValues { (_, clock) ->
                                    clock.track.frameAt(if (quality == CharacterQuality.Static) 0 else now - clock.began)
                                }.toMutableMap()
                                if (input.exactState == null && input.pose == CharacterPose.Speak && character.visemes.isNotEmpty()) {
                                    val shape = if (quality == CharacterQuality.Static) MouthShape.Rest else input.mouth
                                    if (shape != null) paths[CharacterZone.Mouth] =
                                        character.visemes[shape.id] ?: character.visemes["neutral"] ?: character.visemes.getValue("rest")
                                }
                                shown = paths.mapValues { (zone, path) ->
                                    shown[zone]?.takeIf { it.asset == path } ?: PaintedLayer(path,
                                        cache.get(path) ?: decodeFrame(zip, path, character, decodeSize).asImageBitmap().also {
                                            cache.put(path, it)
                                        })
                                }
                                val paintedAt = SystemClock.uptimeMillis()
                                val drawing = buildList {
                                    for (zone in CharacterZone.entries) {
                                        val fade = fades[zone]
                                        val alpha = if (fade == null) 1f else ((paintedAt - fade.began).toFloat() / fade.duration).coerceIn(0f, 1f)
                                        if (alpha >= 1f) fades.remove(zone)
                                        val active = shown[zone]
                                        val previous = fade?.previous?.takeIf { alpha < 1f && it.asset != active?.asset }
                                        if (active != null || previous != null)
                                            add(DrawLayer(active, previous, if (fade?.previous?.asset == active?.asset && active != null) 1f else alpha))
                                    }
                                }
                                value = drawing
                                val next = if (quality == CharacterQuality.Static) null else buildList {
                                    if (fades.isNotEmpty()) add(now + quality.minFrameMs)
                                    for ((zone, clock) in tracks) {
                                        if (input.exactState == null && zone == CharacterZone.Mouth && input.pose == CharacterPose.Speak &&
                                            input.mouth != null && character.visemes.isNotEmpty()) continue
                                        clock.track.nextFrameAt(now - clock.began)?.let { add(clock.began + it) }
                                    }
                                }.minOrNull()
                                val queued = events.tryReceive().getOrNull()
                                if (queued != null) input = queued
                                else if (next == null) input = events.receive()
                                else {
                                    val until = maxOf(next, now + quality.minFrameMs)
                                    withTimeoutOrNull((until - SystemClock.uptimeMillis()).coerceAtLeast(1)) {
                                        events.receive()
                                    }?.let { input = it }
                                }
                            }
                        }
                    }
                } finally {
                    events.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            value = emptyList()
        }
    }
    Canvas(modifier.onSizeChanged { sizePx = maxOf(it.width, it.height) }) {
        val scale = minOf(size.width / character.width, size.height / character.height)
        val left = (size.width - character.width * scale) / 2
        val top = (size.height - character.height * scale) / 2
        for ((layer, previous, alpha) in frames.value) {
            when {
                layer != null && previous != null -> {
                    val old = character.region(previous.asset)
                    val currentRegion = character.region(layer.asset)
                    val bounds = Rect(
                        left + minOf(old.x, currentRegion.x) * scale,
                        top + minOf(old.y, currentRegion.y) * scale,
                        left + maxOf(old.x + old.width, currentRegion.x + currentRegion.width) * scale,
                        top + maxOf(old.y + old.height, currentRegion.y + currentRegion.height) * scale,
                    )
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(bounds, Paint())
                        try {
                            drawCharacterLayer(previous, old, left, top, scale, 1f - alpha)
                            drawCharacterLayer(layer, currentRegion, left, top, scale, alpha, BlendMode.Plus)
                        } finally {
                            canvas.restore()
                        }
                    }
                }
                layer != null -> drawCharacterLayer(layer, character.region(layer.asset), left, top, scale, alpha)
                previous != null -> drawCharacterLayer(previous, character.region(previous.asset), left, top, scale, 1f - alpha)
            }
        }
    }
}

private fun DrawScope.drawCharacterLayer(
    layer: PaintedLayer,
    region: CharacterRegion,
    left: Float,
    top: Float,
    scale: Float,
    alpha: Float,
    blend: BlendMode = BlendMode.SrcOver,
) {
    val x = (left + region.x * scale).roundToInt()
    val y = (top + region.y * scale).roundToInt()
    val right = (left + (region.x + region.width) * scale).roundToInt()
    val bottom = (top + (region.y + region.height) * scale).roundToInt()
    if (right > x && bottom > y && alpha > 0f) drawImage(
        layer.image, dstOffset = IntOffset(x, y), dstSize = IntSize(right - x, bottom - y),
        alpha = alpha, blendMode = blend,
    )
}
