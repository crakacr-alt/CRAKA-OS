package dev.omalauncher.craka

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

internal const val CharacterAssetLimit = 4 * 1024 * 1024
private const val PackLimit = 96 * 1024 * 1024
private const val ManifestLimit = 128 * 1024
private const val FrameLimit = 400
internal val stateName = Regex("[a-z][a-z0-9_]{0,47}")
private val assetName = Regex("animations/[a-zA-Z0-9_-]{1,80}\\.(png|webp)")
internal val digestPattern = Regex("[a-f0-9]{64}")

internal data class CharacterPackClip(val bytes: ByteArray, val loop: Boolean)

internal class CharacterPack(private val file: File) {
    val installed get() = file.isFile

    fun install(input: InputStream, checkImage: (ByteArray) -> Unit) =
        install(input, { _, _, _, _ -> error("Layered frames require a frame validator") }, checkImage = checkImage)

    fun install(
        input: InputStream,
        checkFrame: (ByteArray, String, Int, Int) -> Unit,
        checkActive: () -> Unit = {},
        checkImage: (ByteArray) -> Unit,
    ) {
        val directory = requireNotNull(file.parentFile)
        check(directory.isDirectory || directory.mkdirs())
        val staging = File.createTempFile("companion-", ".zip", directory)
        try {
            staging.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                var total = 0L
                while (true) {
                    checkActive()
                    val size = input.read(buffer)
                    if (size == -1) break
                    total += size
                    require(total <= LayeredPackLimit)
                    output.write(buffer, 0, size)
                }
            }
            validateCharacterPack(staging,
                { bytes, path, width, height -> checkActive(); checkFrame(bytes, path, width, height) },
                { bytes -> checkActive(); checkImage(bytes) },
            )
            checkActive()
            Files.move(staging.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            staging.delete()
        }
    }

    fun remove() = !file.exists() || file.delete()

    fun open(): ZipFile? = if (installed) ZipFile(file) else null

    fun clip(state: String): CharacterPackClip? {
        return open()?.use { zip ->
            val manifest = zip.manifest()
            if (manifest.getInt("schema_version") != 1) return null
            val clips = manifest.getJSONObject("animations")
            val clip = clips.optJSONObject(state) ?: clips.optJSONObject(manifest.optString("fallback", "idle"))
            clip?.let { CharacterPackClip(zip.readEntry(it.getString("file"), CharacterAssetLimit), it.getBoolean("loop")) }
        }
    }
}

internal fun characterPack(context: Context) =
    CharacterPack(File(context.filesDir, "assistant-character/active-pack.zip"))

internal fun validateCharacterPack(file: File, checkImage: (ByteArray) -> Unit) =
    validateCharacterPack(file, { _, _, _, _ -> error("Layered frames require a frame validator") }, checkImage)

private fun validateCharacterPack(
    file: File,
    checkFrame: (ByteArray, String, Int, Int) -> Unit,
    checkImage: (ByteArray) -> Unit,
) {
    require(file.length() in 1..LayeredPackLimit.toLong())
    ZipFile(file).use { zip ->
        val manifest = zip.manifest()
        require(stateName.matches(manifest.getString("id").replace('-', '_')))
        require(manifest.getString("name").length in 1..100)
        if (manifest.getInt("schema_version") == 2) {
            validateLayeredCharacter(zip, parseLayeredCharacter(manifest), checkFrame)
            return
        }
        require(file.length() <= PackLimit && zip.getEntry("manifest.json").size <= ManifestLimit)
        val names = mutableSetOf<String>()
        var total = 0L
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            require(names.size < 100 && names.add(entry.name))
            if (entry.isDirectory) {
                require(entry.name == "animations/")
                continue
            }
            require(entry.name == "manifest.json" || entry.name == "behavior.json" || assetName.matches(entry.name))
            require(entry.size in 1..CharacterAssetLimit.toLong())
            total += entry.size
            require(total <= PackLimit)
        }
        require(manifest.getInt("schema_version") == 1)
        val animations = manifest.getJSONObject("animations")
        require(animations.length() in 1..90)
        require(animations.has(manifest.getString("default_state")))
        require(animations.has(manifest.optString("fallback", "idle")))
        val declared = mutableSetOf("manifest.json")
        if ("animations/" in names) declared.add("animations/")
        if ("behavior.json" in names) {
            JSONObject(zip.readEntry("behavior.json", ManifestLimit).decodeToString())
            declared.add("behavior.json")
        }
        for (state in animations.keys()) {
            require(stateName.matches(state))
            val clip = animations.getJSONObject(state)
            val path = clip.getString("file")
            val frames = clip.getInt("frame_count")
            val fps = clip.getInt("fps")
            require(assetName.matches(path) && frames in 1..FrameLimit)
            require(fps in 0..60 && (frames == 1 || fps > 0))
            clip.getBoolean("loop")
            val expected = clip.getString("sha256")
            require(digestPattern.matches(expected))
            val image = zip.readEntry(path, CharacterAssetLimit)
            if (path.endsWith(".webp")) require(frames == webpFrameCount(image))
            else require(frames == 1 && image.size >= 8 && ByteBuffer.wrap(image).long == 0x89504E470D0A1A0AUL.toLong())
            val actual = characterDigest(image)
            require(expected == actual)
            if (declared.add(path)) checkImage(image)
        }
        require(names == declared)
    }
}

internal fun webpFrameCount(bytes: ByteArray): Int {
    val input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(bytes.size >= 12)
    require(input.int == 0x46464952 && input.int == bytes.size - 8 && input.int == 0x50424557)
    var frames = 0
    while (input.hasRemaining()) {
        require(input.remaining() >= 8)
        val tag = input.int
        val length = input.int
        require(length >= 0 && length.toLong() + length % 2 <= input.remaining().toLong())
        if (tag == 0x464D4E41) {
            frames++
            require(frames <= FrameLimit)
        }
        input.position(input.position() + length + length % 2)
    }
    return frames.coerceAtLeast(1)
}

internal fun characterDigest(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

internal fun ZipFile.manifest() = JSONObject(readEntry("manifest.json", LayeredManifestLimit).decodeToString())

internal fun ZipFile.readEntry(name: String, limit: Int): ByteArray {
    val entry = requireNotNull(getEntry(name))
    require(entry.size in 1..limit.toLong())
    return getInputStream(entry).use { it.readBoundedBytes(limit + 1) }.also { require(it.size.toLong() == entry.size) }
}
