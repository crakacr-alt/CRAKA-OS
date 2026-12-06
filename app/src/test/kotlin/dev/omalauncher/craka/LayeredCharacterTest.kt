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

    @Test fun samplesRigMotionAcrossItsLoopBoundary() {
        val motion = CharacterMotion(
            1_000,
            listOf(
                CharacterMotionKeyframe(0, CharacterTransform(x = 0f)),
                CharacterMotionKeyframe(500, CharacterTransform(x = 8f)),
            ),
        )

        assertEquals(4f, motion.sample(250).x, 0.001f)
        assertEquals(motion.sample(250), motion.sample(1_250))
        assertEquals(0f, motion.sample(1_000).x, 0.001f)
        assertEquals(0f, motion.sample(999).x, 0.01f)
    }

    @Test fun optionalRigLeavesLegacyLayerPlacementAndFallbackIntact() {
        val character = parseLayeredCharacter(manifest())
        assertTrue(character.rig.isEmpty())
        assertEquals(CharacterRegion(0, 0, 1024, 1024), character.region(body))
        assertNull(character.motion(listOf("talk"), CharacterZone.Body))

        val withRig = manifest().put("rig", JSONObject().put("body", JSONObject()
            .put("anchor", org.json.JSONArray(listOf(512, 800)))
            .put("pivot", org.json.JSONArray(listOf(512, 800)))
            .put("motions", JSONObject()
                .put("idle", motionJson(0))
                .put("talk", motionJson(12)))))
        val parsed = parseLayeredCharacter(withRig)

        assertEquals(CharacterTransform(), parsed.motion(listOf("talk"), CharacterZone.Body)?.second?.sample(0))
        assertEquals(12f, parsed.motion(listOf("talk"), CharacterZone.Body)?.second?.sample(500)?.x ?: -1f, 0.001f)
        assertEquals(0f, parsed.motion(listOf("missing"), CharacterZone.Body)?.second?.sample(500)?.x ?: -1f, 0.001f)
    }

    @Test fun rejectsRigPivotsOutsideTheirLayerAndInvalidKeyframes() {
        val cropped = manifest()
            .put("regions", JSONObject().put(mouth, org.json.JSONArray(listOf(467, 487, 90, 48))))
            .put("rig", JSONObject().put("mouth", JSONObject()
                .put("anchor", org.json.JSONArray(listOf(512, 512)))
                .put("pivot", org.json.JSONArray(listOf(91, 24)))
                .put("motions", JSONObject().put("talk", motionJson(0)))))
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(cropped) }

        val unordered = manifest().put("rig", rigWithMotion(motionJson(0).put("keyframes",
            org.json.JSONArray().put(JSONObject().put("at_ms", 0).put("x", 0))
                .put(JSONObject().put("at_ms", 0).put("x", 4)))))
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(unordered) }

        val excessiveScale = manifest().put("rig", rigWithMotion(motionJson(0).put("keyframes",
            org.json.JSONArray().put(JSONObject().put("at_ms", 0).put("scale_x", 1.5))
                .put(JSONObject().put("at_ms", 500)))))
        assertThrows(IllegalArgumentException::class.java) { parseLayeredCharacter(excessiveScale) }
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

    private fun rigWithMotion(motion: JSONObject) = JSONObject()
        .put("body", JSONObject()
            .put("anchor", org.json.JSONArray(listOf(512, 800)))
            .put("pivot", org.json.JSONArray(listOf(512, 800)))
            .put("motions", JSONObject().put("talk", motion)))

    private fun motionJson(x: Int) = JSONObject()
        .put("loop_ms", 1_000)
        .put("keyframes", org.json.JSONArray()
            .put(JSONObject().put("at_ms", 0).put("x", 0))
            .put(JSONObject().put("at_ms", 500).put("x", x)))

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
