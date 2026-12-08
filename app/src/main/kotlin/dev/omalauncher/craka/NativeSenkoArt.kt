package dev.omalauncher.craka

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.PowerManager
import android.os.SystemClock
import android.util.LruCache
import dev.omalauncher.voice.MouthShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal fun nativeCharacterPaths(character: LayeredCharacter, pose: CharacterPose, elapsed: Long,
    quality: CharacterQuality, mouth: MouthShape?): Map<CharacterZone, String> {
    val paths = character.tracks(pose.layeredStates).mapValues { (_, track) ->
        track.frameAt(if (quality == CharacterQuality.Static) 0 else elapsed.coerceAtLeast(0))
    }.toMutableMap()
    if (pose == CharacterPose.Speak && character.visemes.isNotEmpty()) {
        val shape = if (quality == CharacterQuality.Static) MouthShape.Rest else mouth
        if (shape != null) paths[CharacterZone.Mouth] =
            character.visemes[shape.id] ?: character.visemes["neutral"] ?: character.visemes.getValue("rest")
    }
    return paths.toSortedMap()
}

private data class NativeLayer(val image: Bitmap, val region: CharacterRegion, val opacity: Float = 1f)
private data class NativeClock(val track: CharacterTrack, val began: Long)
private data class NativeFade(val previous: String?, val began: Long, val duration: Int)

private class NativeCharacterFrame(
    private val width: Int,
    private val height: Int,
    private val layers: List<NativeLayer>,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var frameAlpha = 255
    override fun getIntrinsicWidth() = width
    override fun getIntrinsicHeight() = height
    override fun draw(canvas: Canvas) {
        val scale = minOf(bounds.width().toFloat() / width, bounds.height().toFloat() / height)
        val x = bounds.left + (bounds.width() - width * scale) / 2f
        val y = bounds.top + (bounds.height() - height * scale) / 2f
        for ((image, region, opacity) in layers) {
            paint.alpha = (frameAlpha * opacity).toInt().coerceIn(0, 255)
            val rect = RectF(x + region.x * scale, y + region.y * scale,
                x + (region.x + region.width) * scale, y + (region.y + region.height) * scale)
            canvas.drawBitmap(image, null, rect, paint)
        }
    }
    override fun setAlpha(alpha: Int) { frameAlpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Drawable opacity API")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal fun nativeSenkoQuality(context: Context, animate: Boolean): CharacterQuality {
    if (!animate || !ValueAnimator.areAnimatorsEnabled()) return CharacterQuality.Static
    val device = coreDevice(context)
    return when {
        device.saver || device.thermal >= PowerManager.THERMAL_STATUS_MODERATE || device.battery in 0..15 || device.lowMemory -> CharacterQuality.Static
        device.thermal >= PowerManager.THERMAL_STATUS_LIGHT || device.battery in 16..25 -> CharacterQuality.Reduced
        else -> CharacterQuality.Full
    }
}

internal suspend fun playNativeLayeredCharacter(context: Context, pose: CharacterPose,
    animate: () -> Boolean, mouth: () -> MouthShape?, preferLayered: Boolean = false,
    currentPose: (() -> CharacterPose)? = null, publish: (Drawable) -> Unit): Boolean {
    if (!preferLayered && characterFile(context, pose).isFile) return false
    return try {
        withContext(Dispatchers.IO) {
            characterPack(context).open()?.use { zip ->
                val manifest = zip.manifest()
                if (manifest.getInt("schema_version") != 2) return@withContext false
                val character = parseLayeredCharacter(manifest)
                val cache = object : LruCache<String, Bitmap>(CharacterQuality.Full.cacheBytes) {
                    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
                }
                var quality = CharacterQuality.Static
                var lastPaths = emptyMap<CharacterZone, String>()
                var nextCheck = 0L
                var selected: CharacterPose? = null
                var clocks = emptyMap<CharacterZone, NativeClock>()
                val fades = mutableMapOf<CharacterZone, NativeFade>()
                var wasFading = false
                while (currentCoroutineContext().isActive) {
                    val now = SystemClock.uptimeMillis()
                    var force = false
                    if (now >= nextCheck) {
                        nextCheck = now + 1000
                        val next = withContext(Dispatchers.Main.immediate) { nativeSenkoQuality(context, animate()) }
                        if (next != quality) { quality = next; cache.evictAll(); fades.clear(); force = true }
                    }
                    val live = withContext(Dispatchers.Main.immediate) { currentPose?.invoke() ?: pose }
                    if (live != selected) {
                        val desired = character.tracks(live.layeredStates)
                        for (zone in CharacterZone.entries) {
                            if (desired[zone] == clocks[zone]?.track) continue
                            val duration = if (selected == null || quality == CharacterQuality.Static || zone == CharacterZone.Mouth) 0
                                else character.blendMs[zone] ?: 120
                            if (duration > 0) fades[zone] = NativeFade(lastPaths[zone], now, duration)
                            else fades.remove(zone)
                        }
                        clocks = desired.mapValues { (zone, track) ->
                            clocks[zone]?.takeIf { it.track == track } ?: NativeClock(track, now)
                        }
                        selected = live
                        force = true
                    }
                    val paths = clocks.mapValues { (_, clock) ->
                        clock.track.frameAt(if (quality == CharacterQuality.Static) 0 else now - clock.began)
                    }.toMutableMap()
                    if (live == CharacterPose.Speak && character.visemes.isNotEmpty()) {
                        val shape = if (quality == CharacterQuality.Static) MouthShape.Rest else mouth()
                        if (shape != null) paths[CharacterZone.Mouth] =
                            character.visemes[shape.id] ?: character.visemes["neutral"] ?: character.visemes.getValue("rest")
                    }
                    val fading = fades.isNotEmpty()
                    if (force || paths != lastPaths || fading || wasFading) {
                        fun layer(path: String, opacity: Float): NativeLayer {
                            val bitmap = cache.get(path) ?: decodeFrame(zip, path, character, quality.maxSide).also { cache.put(path, it) }
                            return NativeLayer(bitmap, character.region(path), opacity)
                        }
                        val layers = buildList {
                            for (zone in CharacterZone.entries) {
                                val active = paths[zone]
                                val fade = fades[zone]
                                val alpha = if (fade == null) 1f else ((now - fade.began).toFloat() / fade.duration).coerceIn(0f, 1f)
                                if (alpha >= 1f) fades.remove(zone)
                                val old = fade?.previous
                                if (old != null && old != active && alpha < 1f) add(layer(old, 1f - alpha))
                                if (active != null) add(layer(active, if (old == active) 1f else alpha))
                            }
                        }
                        val drawable = NativeCharacterFrame(character.width, character.height, layers)
                        withContext(Dispatchers.Main.immediate) { publish(drawable) }
                        lastPaths = paths
                    }
                    wasFading = fades.isNotEmpty()
                    delay(if (quality == CharacterQuality.Static) 120L else quality.minFrameMs)
                }
                true
            } ?: false
        }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { false }
}

internal fun senkoIdlePose(elapsedSeconds: Long, hour: Int): CharacterPose = when {
    elapsedSeconds >= 180 || (hour !in 5..22 && elapsedSeconds >= 60) -> CharacterPose.Sleep
    elapsedSeconds >= 45 -> CharacterPose.Sit
    elapsedSeconds in 20..24 -> CharacterPose.Read
    else -> CharacterPose.Idle
}
