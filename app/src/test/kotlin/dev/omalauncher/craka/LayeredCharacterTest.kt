package dev.omalauncher.craka

import java.io.File
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LayeredCharacterTest {
    @get:Rule val folder = TemporaryFolder()

    private val png = byteArrayOf(1, 2, 3)
    private val body = "frames/body/000.png"
    private val mouth = "frames/mouth/000.png"

    @Test fun resolvesLiveStatesAndLegacyAliasesWithIndependentTracks() {
        val character = parseLayeredCharacter(manifest())
        assertEquals(setOf(CharacterZone.Body, CharacterZone.Mouth), character.tracks(CharacterPose.Speak.layeredStates).keys)
        assertEquals(setOf(CharacterZone.Body), character.tracks(CharacterPose.Listen.layeredStates).keys)
        assertEquals(setOf(CharacterZone.Body), character.tracks(CharacterPose.Idle.layeredStates).keys)
        assertEquals(listOf("work", "write", "type"), CharacterPose.Write.layeredStates)
        assertEquals(listOf("error"), CharacterPose.Error.layeredStates)
        assertEquals(listOf("laugh", "emotion"), CharacterPose.Laugh.layeredStates)
        assertEquals(listOf("walk", "walk_right", "interact"), CharacterPose.Walk.layeredStates)
        assertEquals(listOf("play", "interact"), CharacterPose.Play.layeredStates)
        assertEquals(listOf("eat", "tea"), CharacterPose.Eat.layeredStates)
        assertEquals(listOf("study", "read", "work"), CharacterPose.Study.layeredStates)
        assertEquals(listOf("fall", "error"), CharacterPose.Fall.layeredStates)
    }

    @Test fun previewEnumeratesEveryDeclaredStateWithoutInventingAliases() {
        val data = manifest()
        val states = data.getJSONObject("states")
        states.put("wave", JSONObject().put("body", "still"))
        states.put("appear", JSONObject().put("body", "still"))
        val character = parseLayeredCharacter(data)
        assertEquals(listOf("idle", "appear", "talk", "wave"), character.previewStateNames())
        assertEquals(setOf(CharacterZone.Body), character.states.getValue("wave").keys)
    }

    @Test fun privateEasterEggIsNotPartOfNormalPreview() {
        val data = manifest()
        assertFalse(parseLayeredCharacter(data).hasPrivateEasterEgg())
        data.getJSONObject("states").put(PRIVATE_COMPANION_STATE, JSONObject().put("body", "talking"))
        val character = parseLayeredCharacter(data)
        assertTrue(character.hasPrivateEasterEgg())
        assertFalse(PRIVATE_COMPANION_STATE in character.previewStateNames())
        assertEquals(setOf(CharacterZone.Body), character.states.getValue(PRIVATE_COMPANION_STATE).keys)
        assertEquals(character.tracks(listOf("idle")), character.tracks(listOf(PRIVATE_COMPANION_STATE)))
    }

    @Test fun privateEasterEggCannotBeTheDefaultOrFallback() {
        for (field in listOf("default_state", "fallback")) {
            val data = manifest().put(field, PRIVATE_COMPANION_STATE)
            data.getJSONObject("states").put(PRIVATE_COMPANION_STATE, JSONObject().put("body", "still"))
            assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(data) }
        }
    }

    @Test fun independentHandsAreOptionalAndOrderedBeforeEffects() {
        val data = manifest()
        data.getJSONObject("states").getJSONObject("idle").put("hands", "talking")
        val character = parseLayeredCharacter(data)
        assertEquals(listOf(mouth, body), character.tracks(listOf("idle")).getValue(CharacterZone.Hands).frames)
        assertTrue(CharacterZone.Hands.ordinal > CharacterZone.Body.ordinal)
        assertTrue(CharacterZone.Hands.ordinal < CharacterZone.Effects.ordinal)
        assertFalse(CharacterZone.Hands in parseLayeredCharacter(manifest()).tracks(listOf("idle")))
    }

    @Test fun samplesTheTrackClockAndHoldsTheLastFrameOfOneShots() {
        val loop = CharacterTrack(listOf("one", "two", "three"), 40, true)
        val once = loop.copy(loop = false)
        assertEquals("one", loop.frameAt(24))
        assertEquals("two", loop.frameAt(25))
        assertEquals("one", loop.frameAt(75))
        assertEquals("three", once.frameAt(1_200))
        assertEquals(50L, once.nextFrameAt(25))
        assertNull(once.nextFrameAt(50))
        assertNull(CharacterTrack(listOf("one"), 0, true).nextFrameAt(0))
    }

    @Test fun gesturesAndErrorsYieldToLiveSpeechAndWork() {
        assertEquals(CharacterPose.Speak, companionPose(speaking = true, thinking = true, failed = true))
        assertEquals(CharacterPose.Listen, companionPose(listening = true, interaction = CharacterPose.Jump))
        assertEquals(CharacterPose.Write, companionPose(working = true, thinking = true))
        assertEquals(CharacterPose.Jump, companionPose(interaction = CharacterPose.Jump, sleeping = true))
        assertEquals(CharacterPose.Sleep, companionPose(sleeping = true))
        assertEquals(CharacterPose.Idle, companionPose())
    }

    @Test fun rejectsUnknownZonesAndUnsafePaths() {
        val unknown = manifest()
        unknown.getJSONObject("states").getJSONObject("idle").put("unknown", "still")
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(unknown) }

        val traversal = manifest()
        traversal.getJSONObject("assets").put("frames/../body.png", characterDigest(png))
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(traversal) }
    }

    @Test fun validatesAnchorsVisemesAndTransitionLimits() {
        val data = manifest()
            .put("regions", JSONObject().put(mouth, org.json.JSONArray(listOf(467, 487, 90, 48))))
            .put("visemes", JSONObject().put("rest", mouth))
            .put("blend_ms", JSONObject().put("ears", 90))
        val character = parseLayeredCharacter(data)
        assertEquals(CharacterRegion(467, 487, 90, 48), character.region(mouth))
        assertEquals(CharacterRegion(0, 0, 1024, 1024), character.region(body))
        assertEquals(mouth, character.visemes["rest"])
        assertEquals(90, character.blendMs[CharacterZone.Ears])
        data.getJSONObject("regions").put(mouth, org.json.JSONArray(listOf(1020, 0, 8, 8)))
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(data) }
        data.remove("regions")
        data.getJSONObject("blend_ms").put("ears", 251)
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(data) }
        data.remove("blend_ms")
        data.getJSONObject("visemes").remove("rest")
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(data) }
    }

    @Test fun validatesFramesAndPreservesPackOnBadOrCancelledReplacement() {
        val active = File(folder.root, "active.zip")
        val pack = CharacterPack(active)
        val checked = mutableListOf<String>()
        val good = archive(manifest())
        good.inputStream().use { input ->
            pack.install(input, { bytes, path, width, height ->
                assertArrayEquals(png, bytes)
                assertEquals(1024, width)
                assertEquals(1024, height)
                checked.add(path)
            }) { fail("v1 decoder called") }
        }
        assertEquals(setOf(body, mouth), checked.toSet())

        val brokenManifest = manifest()
        brokenManifest.getJSONObject("assets").put(mouth, "0".repeat(64))
        archive(brokenManifest).inputStream().use { input ->
            assertThrows(IllegalArgumentException::class.java) { pack.install(input, { _, _, _, _ -> }) {} }
        }
        good.inputStream().use { input ->
            assertThrows(CancellationException::class.java) {
                pack.install(input, { _, _, _, _ -> }, { throw CancellationException() }) {}
            }
        }
        assertArrayEquals(good.readBytes(), active.readBytes())
        assertNull(pack.clip("speak"))
    }

    private fun manifest() = JSONObject("""
        {
          "schema_version": 2, "id": "test_layers", "name": "Layers",
          "canvas": {"width": 1024, "height": 1024}, "default_state": "idle", "fallback": "idle",
          "assets": {"$body":"${characterDigest(png)}", "$mouth":"${characterDigest(png)}"},
          "tracks": {
            "still": {"fps": 0, "loop": false, "frames": ["$body"]},
            "talking": {"fps": 40, "loop": true, "frames": ["$mouth","$body"]}
          },
          "states": {"idle": {"body":"still"}, "talk": {"body":"still", "mouth":"talking"}}
        }
    """.trimIndent())

    private fun archive(manifest: JSONObject): File {
        val file = folder.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((path, bytes) in mapOf("manifest.json" to manifest.toString().encodeToByteArray(), body to png, mouth to png)) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }
}
