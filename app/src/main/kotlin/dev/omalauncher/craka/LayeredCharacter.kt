package dev.omalauncher.craka

import org.json.JSONObject
import java.util.zip.ZipFile

internal const val LayeredPackLimit = 512 * 1024 * 1024
internal const val LayeredManifestLimit = 4 * 1024 * 1024
private const val ExpandedPackLimit = 768 * 1024 * 1024
private const val MaxPackAssets = 12_000
private val framePath = Regex("frames/(?:[a-zA-Z0-9_-]{1,48}/){0,4}[a-zA-Z0-9_-]{1,80}\\.(png|webp)")

internal enum class CharacterZone {
    Tail, Body, Clothes, Hair, Ears, Face, Eyes, Mouth, Effects,
}

internal data class CharacterTrack(val frames: List<String>, val fps: Int, val loop: Boolean) {
    fun frameAt(elapsedMs: Long): String {
        val frame = elapsedMs * fps / 1000
        val index = if (loop) frame % frames.size else frame.coerceAtMost(frames.lastIndex.toLong())
        return frames[index.toInt()]
    }

    fun nextFrameAt(elapsedMs: Long): Long? {
        if (frames.size == 1) return null
        val next = elapsedMs * fps / 1000 + 1
        if (!loop && next >= frames.size) return null
        return (next * 1000 + fps - 1) / fps
    }
}

internal data class CharacterRegion(val x: Int, val y: Int, val width: Int, val height: Int)

internal data class CharacterPoint(val x: Float, val y: Float)

internal data class CharacterTransform(
    val x: Float = 0f,
    val y: Float = 0f,
    val rotation: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
) {
    fun interpolate(other: CharacterTransform, progress: Float): CharacterTransform {
        val eased = progress * progress * (3f - 2f * progress)
        fun mix(from: Float, to: Float) = from + (to - from) * eased
        return CharacterTransform(
            mix(x, other.x), mix(y, other.y), mix(rotation, other.rotation),
            mix(scaleX, other.scaleX), mix(scaleY, other.scaleY),
        )
    }
}

internal data class CharacterMotionKeyframe(val atMs: Long, val transform: CharacterTransform)

internal data class CharacterMotion(val loopMs: Long, val keyframes: List<CharacterMotionKeyframe>) {
    fun sample(elapsedMs: Long): CharacterTransform {
        val time = elapsedMs.coerceAtLeast(0) % loopMs
        val index = keyframes.indexOfLast { it.atMs <= time }.coerceAtLeast(0)
        val from = keyframes[index]
        val to = keyframes.getOrNull(index + 1)
            ?: CharacterMotionKeyframe(loopMs, keyframes.first().transform)
        return from.transform.interpolate(to.transform, (time - from.atMs).toFloat() / (to.atMs - from.atMs))
    }
}

internal data class CharacterRigZone(
    val anchor: CharacterPoint,
    val pivot: CharacterPoint,
    val motions: Map<String, CharacterMotion>,
)

internal data class LayeredCharacter(
    val width: Int,
    val height: Int,
    val defaultState: String,
    val fallback: String,
    val states: Map<String, Map<CharacterZone, CharacterTrack>>,
    val assets: Map<String, String>,
    val regions: Map<String, CharacterRegion> = emptyMap(),
    val visemes: Map<String, String> = emptyMap(),
    val blendMs: Map<CharacterZone, Int> = emptyMap(),
    val rig: Map<CharacterZone, CharacterRigZone> = emptyMap(),
) {
    fun region(path: String) = regions[path] ?: CharacterRegion(0, 0, width, height)

    fun tracks(statesToTry: List<String>): Map<CharacterZone, CharacterTrack> =
        (statesToTry + if (statesToTry == listOf("idle")) defaultState else fallback)
            .firstNotNullOf { states[it] }

    fun motion(statesToTry: List<String>, zone: CharacterZone): Pair<CharacterRigZone, CharacterMotion>? {
        val layer = rig[zone] ?: return null
        val state = (statesToTry + if (statesToTry == listOf("idle")) defaultState else fallback)
            .firstOrNull { it in layer.motions } ?: return null
        return layer to layer.motions.getValue(state)
    }
}

internal fun parseLayeredCharacter(manifest: JSONObject): LayeredCharacter {
    require(manifest.getInt("schema_version") == 2)
    val canvas = manifest.getJSONObject("canvas")
    val width = canvas.getInt("width")
    val height = canvas.getInt("height")
    require(width in 1..2048 && height in 1..2048)

    val index = manifest.getJSONObject("assets")
    require(index.length() in 1..MaxPackAssets)
    val assets = index.keys().asSequence().associateWith { path ->
        require(framePath.matches(path))
        index.getString(path).also { require(digestPattern.matches(it)) }
    }

    val definitions = manifest.getJSONObject("tracks")
    require(definitions.length() in 1..2048)
    val usedAssets = mutableSetOf<String>()
    val tracks = definitions.keys().asSequence().associateWith { id ->
        require(stateName.matches(id))
        val track = definitions.getJSONObject(id)
        val frames = track.getJSONArray("frames")
        val fps = track.getInt("fps")
        require(frames.length() in 1..400 && fps in 0..60 && (frames.length() == 1 || fps > 0))
        CharacterTrack(List(frames.length()) { index ->
            frames.getString(index).also {
                require(it in assets)
                usedAssets.add(it)
            }
        }, fps, track.getBoolean("loop"))
    }
    val regions = manifest.optJSONObject("regions")?.let { crop ->
        crop.keys().asSequence().associateWith { path ->
            require(path in assets)
            val rect = crop.getJSONArray(path)
            require(rect.length() == 4)
            val (x, y, w, h) = List(4) { rect.getInt(it) }
            require(w in 1..width && h in 1..height && x in 0..width - w && y in 0..height - h)
            CharacterRegion(x, y, w, h)
        }
    }.orEmpty()
    val visemes = manifest.optJSONObject("visemes")?.let { sources ->
        val valid = dev.omalauncher.voice.MouthShape.entries.map { it.id }.toSet()
        require(sources.has("rest"))
        sources.keys().asSequence().associateWith { shape ->
            require(shape in valid)
            sources.getString(shape).also { path ->
                require(path in assets)
                usedAssets.add(path)
            }
        }
    }.orEmpty()
    require(assets.keys == usedAssets)

    val entries = manifest.getJSONObject("states")
    require(entries.length() in 1..128)
    val usedTracks = mutableSetOf<String>()
    val zones = CharacterZone.entries.associateBy { it.name.lowercase() }
    val states = entries.keys().asSequence().associateWith { state ->
        require(stateName.matches(state))
        val layers = entries.getJSONObject(state)
        require(layers.length() in 1..zones.size)
        layers.keys().asSequence().associate { zone ->
            val track = layers.getString(zone)
            usedTracks.add(track)
            requireNotNull(zones[zone]) to requireNotNull(tracks[track])
        }.also { require(CharacterZone.Body in it) }
    }
    require(tracks.keys == usedTracks)
    val defaultState = manifest.getString("default_state")
    val fallback = manifest.optString("fallback", defaultState)
    require(defaultState in states && fallback in states)
    val blendMs = manifest.optJSONObject("blend_ms")?.let { durations ->
        durations.keys().asSequence().associate { zone ->
            val duration = durations.getInt(zone)
            require(duration in 0..250 && zone != "mouth")
            requireNotNull(zones[zone]) to duration
        }
    }.orEmpty()
    val rig = manifest.optJSONObject("rig")?.let { definitionsByZone ->
        require(definitionsByZone.length() <= CharacterZone.entries.size)
        definitionsByZone.keys().asSequence().associate { zoneName ->
            val zone = requireNotNull(zones[zoneName])
            val definition = definitionsByZone.getJSONObject(zoneName)
            fun point(name: String): CharacterPoint {
                val values = definition.getJSONArray(name)
                require(values.length() == 2)
                val x = values.getDouble(0).toFloat()
                val y = values.getDouble(1).toFloat()
                require(x.isFinite() && y.isFinite() && x in 0f..width.toFloat() && y in 0f..height.toFloat())
                return CharacterPoint(x, y)
            }
            val motions = definition.getJSONObject("motions").let { byState ->
                require(byState.length() in 1..128)
                byState.keys().asSequence().associate { state ->
                    require(stateName.matches(state) && state in states)
                    val motion = byState.getJSONObject(state)
                    val loopMs = motion.getLong("loop_ms")
                    require(loopMs in 250..120_000)
                    val frames = motion.getJSONArray("keyframes")
                    require(frames.length() in 2..64)
                    var previousAt = -1L
                    val keyframes = List(frames.length()) { index ->
                        val frame = frames.getJSONObject(index)
                        val atMs = frame.getLong("at_ms")
                        require(atMs in 0 until loopMs && atMs > previousAt)
                        previousAt = atMs
                        fun value(name: String, default: Double): Float = frame.optDouble(name, default).toFloat()
                            .also { require(it.isFinite()) }
                        val transform = CharacterTransform(
                            value("x", 0.0), value("y", 0.0), value("rotation", 0.0),
                            value("scale_x", 1.0), value("scale_y", 1.0),
                        )
                        require(transform.x in -width.toFloat()..width.toFloat())
                        require(transform.y in -height.toFloat()..height.toFloat())
                        require(transform.rotation in -90f..90f)
                        require(transform.scaleX in 0.8f..1.2f && transform.scaleY in 0.8f..1.2f)
                        CharacterMotionKeyframe(atMs, transform)
                    }
                    require(keyframes.first().atMs == 0L)
                    state to CharacterMotion(loopMs, keyframes)
                }
            }
            zone to CharacterRigZone(point("anchor"), point("pivot"), motions)
        }
    }.orEmpty()
    for ((zone, definition) in rig) {
        val paths = states.values.asSequence().mapNotNull { it[zone] }.flatMap { it.frames.asSequence() }
        require(paths.all { path ->
            val region = regions[path] ?: CharacterRegion(0, 0, width, height)
            definition.pivot.x <= region.width && definition.pivot.y <= region.height
        })
    }
    return LayeredCharacter(width, height, defaultState, fallback, states, assets, regions, visemes, blendMs, rig)
}

internal fun validateLayeredCharacter(
    zip: ZipFile,
    character: LayeredCharacter,
    checkFrame: (ByteArray, String, Int, Int) -> Unit,
) {
    val expected = character.assets.keys + "manifest.json"
    val names = mutableSetOf<String>()
    var expanded = 0L
    val entries = zip.entries()
    while (entries.hasMoreElements()) {
        val entry = entries.nextElement()
        require(!entry.isDirectory && entry.name in expected && names.add(entry.name))
        require(entry.size in 1..CharacterAssetLimit.toLong())
        expanded += entry.size
        require(expanded <= ExpandedPackLimit)
    }
    require(names == expected)
    for ((path, hash) in character.assets) {
        val bytes = zip.readEntry(path, CharacterAssetLimit)
        require(hash == characterDigest(bytes))
        if (path.endsWith(".webp")) require(webpFrameCount(bytes) == 1)
        val region = character.region(path)
        checkFrame(bytes, path, region.width, region.height)
    }
}
