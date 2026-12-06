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
import androidx.compose.ui.graphics.ImageBitmap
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
    Static(256, Long.MAX_VALUE, 512 * 1024),
    Reduced(384, 67, 3 * 1024 * 1024),
    Full(768, 16, 8 * 1024 * 1024),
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
    val lowRam = remember(context) { context.getSystemService(ActivityManager::class.java).isLowRamDevice }
    val quality by produceState(CharacterQuality.Static, animate, compact, power, lowRam) {
        value = CharacterQuality.Static
        if (!animate) return@produceState
        while (true) {
            val heat = power.currentThermalStatus
            value = when {
                !ValueAnimator.areAnimatorsEnabled() || power.isPowerSaveMode ||
                    heat >= PowerManager.THERMAL_STATUS_MODERATE -> CharacterQuality.Static
                compact || lowRam || heat >= PowerManager.THERMAL_STATUS_LIGHT -> CharacterQuality.Reduced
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

private fun decodeFrame(zip: ZipFile, path: String, character: LayeredCharacter, maxSide: Int): Bitmap {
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

private data class CharacterInputs(val pose: CharacterPose, val mouth: MouthShape?)
private data class PaintedLayer(val asset: String, val image: ImageBitmap)
private data class LayerBlend(val previous: PaintedLayer?, val began: Long, val duration: Int)
private data class DrawLayer(val layer: PaintedLayer, val alpha: Float)
private data class TrackClock(val track: CharacterTrack, val began: Long)

@Composable
internal fun LayeredCharacterArt(
    character: LayeredCharacter,
    pose: CharacterPose,
    mouth: MouthShape?,
    quality: CharacterQuality,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val current = rememberUpdatedState(CharacterInputs(pose, mouth.takeUnless { quality == CharacterQuality.Static }))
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
                            var previousPose: CharacterPose? = null
                            var tracks = emptyMap<CharacterZone, TrackClock>()
                            var shown = emptyMap<CharacterZone, PaintedLayer>()
                            val fades = mutableMapOf<CharacterZone, LayerBlend>()
                            while (true) {
                                val now = SystemClock.uptimeMillis()
                                if (input.pose != previousPose) {
                                    val desired = character.tracks(input.pose.layeredStates)
                                    previousPose = input.pose
                                    for (zone in CharacterZone.entries) {
                                        if (desired[zone] == tracks[zone]?.track) continue
                                        val ms = if (zone == CharacterZone.Mouth || quality == CharacterQuality.Static) 0
                                            else character.blendMs[zone] ?: 120
                                        if (ms > 0) fades[zone] = LayerBlend(shown[zone], now, ms)
                                        else fades.remove(zone)
                                    }
                                    tracks = desired.mapValues { (zone, track) ->
                                        tracks[zone]?.takeIf { it.track == track } ?: TrackClock(track, now)
                                    }
                                }
                                val paths = tracks.mapValues { (_, clock) ->
                                    clock.track.frameAt(if (quality == CharacterQuality.Static) 0 else now - clock.began)
                                }.toMutableMap()
                                if (input.pose == CharacterPose.Speak && character.visemes.isNotEmpty()) {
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
                                        fade?.previous?.takeIf { alpha < 1f && it.asset != shown[zone]?.asset }?.let {
                                            add(DrawLayer(it, 1f - alpha))
                                        }
                                        shown[zone]?.let { add(DrawLayer(it, if (fade?.previous?.asset == it.asset) 1f else alpha)) }
                                    }
                                }
                                value = drawing
                                val next = if (quality == CharacterQuality.Static) null else buildList {
                                    if (fades.isNotEmpty()) add(now + quality.minFrameMs)
                                    for ((zone, clock) in tracks) {
                                        if (zone == CharacterZone.Mouth && input.pose == CharacterPose.Speak &&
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
        for ((layer, alpha) in frames.value) {
            val region = character.region(layer.asset)
            val x = (left + region.x * scale).roundToInt()
            val y = (top + region.y * scale).roundToInt()
            val right = (left + (region.x + region.width) * scale).roundToInt()
            val bottom = (top + (region.y + region.height) * scale).roundToInt()
            if (right > x && bottom > y) drawImage(layer.image, dstOffset = IntOffset(x, y),
                dstSize = IntSize(right - x, bottom - y), alpha = alpha)
        }
    }
}
