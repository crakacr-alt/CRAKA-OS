package dev.omalauncher

import android.content.Context
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.omalauncher.net.httpGet
import dev.omalauncher.system.installerOf
import dev.omalauncher.system.openUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** An install an F-Droid client made never asks GitHub: F-Droid ships each release some days later and updates it itself. */
class LauncherUpdates(
    private val context: Context,
) {
    private val fromFdroid = installerOf(context) in FDROID_CLIENTS
    private val scope = MainScope()
    private var checkedAt = 0L

    private var page: String? = null

    var available by mutableStateOf(false)
        private set

    var checking by mutableStateOf(false)
        private set

    var failed by mutableStateOf(false)
        private set

    var version by mutableStateOf<String?>(null)
        private set

    fun check(force: Boolean = false) {
        val community = BuildConfig.APPLICATION_ID == "io.craka.os.community"
        if ((!community && BuildConfig.APPLICATION_ID != "dev.omalauncher") || fromFdroid || checking) return
        if (!force && System.currentTimeMillis() - checkedAt < CHECK_EVERY) return
        checking = true
        failed = false
        scope.launch {
            try {
                val url = if (community) COMMUNITY_RELEASES else RELEASES
                val json = withContext(Dispatchers.IO) { String(httpGet(url)) }
                val newer = newerRelease(json, BuildConfig.VERSION_NAME, community)
                page = newer?.second
                version = newer?.first
                available = newer != null
                checkedAt = System.currentTimeMillis()
            } catch (e: Exception) {
                failed = true
                Log.w(TAG, "checking GitHub for a release failed", e)
            } finally {
                checking = false
            }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun start(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        val page = page ?: return
        if (!context.openUrl(page)) Log.w(TAG, "no app opens $page")
    }

    @Suppress("UNUSED_PARAMETER")
    fun onResult(resultCode: Int) {}

    internal companion object {
        const val TAG = "LauncherUpdates"
        const val RELEASES = "https://api.github.com/repos/SimonSchubert/omalauncher/releases?per_page=20"
        const val COMMUNITY_RELEASES = "https://api.github.com/repos/crakacr-alt/CRAKA-OS/releases?per_page=20"
        const val CHECK_EVERY = 60 * 60_000L

        val FDROID_CLIENTS = setOf("org.fdroid.fdroid", "org.fdroid.basic", "com.looker.droidify", "com.machiav3lli.fdroid")

        private val TAG_VERSION = Regex("""v(\d+(?:\.\d+)*)""")

        /** GitHub releases also hold drafts, pre-releases and tags that aren't the app's, like mesa-zink-…; the app's are like v1.5.0. */
        fun newerRelease(
            json: String,
            current: String,
            community: Boolean = false,
        ): Pair<String, String>? {
            val releases = JSONArray(json)
            val versions =
                (0 until releases.length()).mapNotNull { i ->
                    val r = releases.getJSONObject(i)
                    if (r.optBoolean("draft") || r.optBoolean("prerelease")) return@mapNotNull null
                    val tag = r.optString("tag_name")
                    if (community && !tag.endsWith("-community")) return@mapNotNull null
                    val version = TAG_VERSION.matchEntire(if (community) tag.removeSuffix("-community") else tag)
                        ?.groupValues?.get(1) ?: return@mapNotNull null
                    val page = r.optString("html_url")
                    if (community) {
                        if (page != "https://github.com/crakacr-alt/CRAKA-OS/releases/tag/" + tag) return@mapNotNull null
                        val assets = r.optJSONArray("assets") ?: return@mapNotNull null
                        val filename = "CRAKA-OS-Community-" + version + "-arm64.apk"
                        val hasApk = (0 until assets.length()).any { index ->
                            val asset = assets.optJSONObject(index)
                            asset != null && asset.optString("name") == filename && asset.optString("state") == "uploaded"
                        }
                        if (!hasApk) return@mapNotNull null
                    }
                    version to page
                }
            return versions.filter { compareVersions(it.first, current.removeSuffix("-community")) > 0 }.maxWithOrNull { a, b -> compareVersions(a.first, b.first) }
        }

        fun compareVersions(
            a: String,
            b: String,
        ): Int {
            val x = a.split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
                if (c != 0) return c
            }
            return 0
        }
    }
}
