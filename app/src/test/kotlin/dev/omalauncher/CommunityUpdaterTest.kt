package dev.omalauncher

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommunityUpdaterTest {
    private fun release(version: String, preview: Boolean = false, apk: Boolean = true): JSONObject {
        val tag = "v" + version + "-community"
        val file = JSONObject().put("name", "CRAKA-OS-Community-" + version + "-arm64.apk").put("state", "uploaded")
        return JSONObject().put("tag_name", tag).put("prerelease", preview)
            .put("html_url", "https://github.com/crakacr-alt/CRAKA-OS/releases/tag/" + tag)
            .put("assets", JSONArray().apply { if (apk) put(file) })
    }

    @Test
    fun findsTheNewestInstallableCommunityRelease() {
        val records = JSONArray().put(release("0.3.8")).put(release("0.4.0"))
            .put(release("0.5.0", preview = true)).put(release("1.0.0", apk = false))
        val found = LauncherUpdates.newerRelease(records.toString(), "0.3.9-community", community = true)
        assertEquals("0.4.0", found?.first)
        assertEquals("https://github.com/crakacr-alt/CRAKA-OS/releases/tag/v0.4.0-community", found?.second)
    }

    @Test
    fun ignoresANonCanonicalReleasePage() {
        val record = release("0.4.0").put("html_url", "https://example.test/other")
        assertNull(LauncherUpdates.newerRelease(JSONArray().put(record).toString(), "0.3.0-community", community = true))
    }
}
