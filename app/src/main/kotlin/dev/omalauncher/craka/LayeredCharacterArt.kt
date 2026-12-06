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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.nio.ByteBuffer
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.math.roundToInt

internal enum class CharacterQuality(val maxSide: Int, val minFrameMs: Long) {
    Static(256, Long.MAX_VALUE), Reduced(384, 67), Full(768, 16),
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
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        require(!info.isAnimated && info.size.width == character.width && info.size.height == character.height)
        val scale = maxSide.toFloat() / maxOf(character.width, character.height)
        if (scale < 1f) decoder.setTargetSize(
            (character.width * scale).roundToInt().coerceAtLeast(1),
            (character.height * scale).roundToInt().coerceAtLeast(1),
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
        val bitmaps = layers.values.map { decodeFrame(zip, it.frames.first(), character, 192) }
        val first = bitmaps.first()
        Bitmap.createBitmap(first.width, first.height, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = android.graphics.Canvas(bitmap)
            for (layer in bitmaps) {
                canvas.drawBitmap(layer, 0f, 0f, null)
                layer.recycle()
            }
        }
    }

@Composable
internal fun LayeredCharacterArt(character: LayeredCharacter, pose: CharacterPose, quality: CharacterQuality, modifier: Modifier) {
    val context = LocalContext.current
    val cache = remember(context) {
        object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
        }
    }
    val frames = key(pose) {
        produceState(emptyList<ImageBitmap>(), context, character, quality) {
            try {
                withContext(Dispatchers.IO) {
                    characterPack(context).open()?.use { zip ->
                        val tracks = character.tracks(pose.layeredStates).toSortedMap().values
                        var elapsed = 0L
                        var shown = emptyMap<String, Bitmap>()
                        var previous = emptyList<String>()
                        var started = SystemClock.uptimeMillis()
                        while (true) {
                            yield()
                            val requested = tracks.map { it.frameAt(elapsed) }
                            if (requested != previous) {
                                shown = requested.distinct().associateWith { path ->
                                    shown[path] ?: cache.get(path) ?: decodeFrame(zip, path, character, quality.maxSide).also {
                                        cache.put(path, it)
                                    }
                                }
                                previous = requested
                                if (elapsed == 0L) started = SystemClock.uptimeMillis()
                                value = requested.map { shown.getValue(it).asImageBitmap() }
                            }
                            if (quality == CharacterQuality.Static) break
                            val next = tracks.mapNotNull { it.nextFrameAt(elapsed) }.minOrNull() ?: break
                            val target = maxOf(next, elapsed + quality.minFrameMs)
                            delay((started + target - SystemClock.uptimeMillis()).coerceAtLeast(1))
                            elapsed = SystemClock.uptimeMillis() - started
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                value = emptyList()
            }
        }
    }
    Canvas(modifier) {
        val images = frames.value
        val first = images.firstOrNull() ?: return@Canvas
        val ratio = minOf(size.width / first.width, size.height / first.height)
        val width = (first.width * ratio).roundToInt()
        val height = (first.height * ratio).roundToInt()
        val bounds = IntSize(width, height)
        val origin = IntOffset(((size.width - width) / 2).roundToInt(), ((size.height - height) / 2).roundToInt())
        for (image in images) drawImage(image, dstOffset = origin, dstSize = bounds)
    }
}
