package dev.omalauncher.craka

import org.json.JSONObject
import java.util.zip.ZipFile

internal const val LayeredPackLimit = 512 * 1024 * 1024
internal const val LayeredManifestLimit = 4 * 1024 * 1024
private const val ExpandedPackLimit = 768 * 1024 * 1024
private const val MaxPackAssets = 12_000
internal const val PRIVATE_COMPANION_STATE = "private_easter_egg"
private val framePath = Regex("frames/(?:[a-zA-Z0-9_-]{1,48}/){0,4}[a-zA-Z0-9_-]{1,80}\\.(png|webp)")

internal enum class CharacterZone {
    Tail, Body, Clothes, Hair, Ears, Face, Eyes, Mouth, Hands, Effects,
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
) {
    fun previewStateNames(): List<String> = listOf(defaultState) + states.keys.filter { it != defaultState && it != PRIVATE_COMPANION_STATE }.sorted()

    fun hasPrivateEasterEgg(): Boolean = PRIVATE_COMPANION_STATE in states

    fun region(path: String) = regions[path] ?: CharacterRegion(0, 0, width, height)

    fun tracks(statesToTry: List<String>): Map<CharacterZone, CharacterTrack> =
        (statesToTry + if (statesToTry == listOf("idle")) defaultState else fallback)
            .firstNotNullOf { state -> states[state].takeUnless { state == PRIVATE_COMPANION_STATE } }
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
    require(defaultState != PRIVATE_COMPANION_STATE && fallback != PRIVATE_COMPANION_STATE)
    val blendMs = manifest.optJSONObject("blend_ms")?.let { durations ->
        durations.keys().asSequence().associate { zone ->
            val duration = durations.getInt(zone)
            require(duration in 0..250 && zone != "mouth")
            requireNotNull(zones[zone]) to duration
        }
    }.orEmpty()
    return LayeredCharacter(width, height, defaultState, fallback, states, assets, regions, visemes, blendMs)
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
