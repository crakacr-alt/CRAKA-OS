package dev.omalauncher.craka

import android.content.SharedPreferences
import android.os.PowerManager
import java.time.LocalDate
import java.time.ZoneOffset

internal enum class SenkoMode { Local, Hybrid, Council, Auto, Learning }

internal data class SenkoRoute(val mode: SenkoMode, val task: String, val explicit: Boolean = false) {
    val wantsCloud get() = mode == SenkoMode.Hybrid || mode == SenkoMode.Council
}

internal fun senkoMode(prefs: SharedPreferences): SenkoMode =
    SenkoMode.entries.firstOrNull { it.name == prefs.getString("senko_mode", null) } ?: SenkoMode.Local

internal fun senkoExplicitRoute(request: String): SenkoRoute? {
    val match = Regex("^(local|локально|hybrid|гибрид|council|совет ии|совет агентов):\\s*(.+)$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).matchEntire(request.trim()) ?: return null
    val task = match.groupValues[2].trim()
    if (task.isBlank()) return null
    val mode = when (match.groupValues[1].lowercase(java.util.Locale.ROOT)) {
        "local", "локально" -> SenkoMode.Local
        "hybrid", "гибрид" -> SenkoMode.Hybrid
        else -> SenkoMode.Council
    }
    return SenkoRoute(mode, task, true)
}

internal fun senkoRoute(mode: SenkoMode, request: String): SenkoRoute {
    senkoExplicitRoute(request)?.let { return it }
    if (mode != SenkoMode.Auto) return SenkoRoute(mode, request)
    val complex = request.length >= 320 ||
        Regex("(^|\\s)(сравни|проанализируй|архитектур[ау]|аудит|отладь|compare|analyze|architecture|debug|audit)([ !.,?:]|$)",
            RegexOption.IGNORE_CASE).containsMatchIn(request)
    return SenkoRoute(if (complex) SenkoMode.Hybrid else SenkoMode.Local, request)
}

internal fun senkoCloudPermitted(route: SenkoRoute, consent: Boolean, automaticConsent: Boolean): Boolean =
    route.wantsCloud && consent && (route.explicit || automaticConsent)

internal fun senkoExtraReviewAllowed(device: CoreDevice): Boolean =
    coreInferenceAllowed(device) && !device.saver && device.thermal < PowerManager.THERMAL_STATUS_MODERATE &&
        (device.charging || device.battery !in 0..22)

internal fun senkoCloudLimit(prefs: SharedPreferences) = prefs.getInt("senko_cloud_daily_limit", 3).coerceIn(0, 20)

internal data class SenkoQuota(val used: Int, val limit: Int) {
    val remaining get() = (limit - used).coerceAtLeast(0)
}

internal fun senkoQuotaUsed(storedDay: String?, today: String, used: Int): Int =
    if (storedDay != null && storedDay >= today) used.coerceAtLeast(0) else 0

internal object SenkoCloudQuota {
    private const val DAY = "senko_cloud_day"
    private const val COUNT = "senko_cloud_attempts"
    private fun today() = LocalDate.now(ZoneOffset.UTC).toString()

    @Synchronized fun status(prefs: SharedPreferences): SenkoQuota =
        SenkoQuota(senkoQuotaUsed(prefs.getString(DAY, null), today(), prefs.getInt(COUNT, 0)), senkoCloudLimit(prefs))

    @Synchronized fun reserve(prefs: SharedPreferences): Boolean {
        val today = today()
        val previousDay = prefs.getString(DAY, null)
        val count = senkoQuotaUsed(previousDay, today, prefs.getInt(COUNT, 0))
        if (count >= senkoCloudLimit(prefs)) return false
        return prefs.edit().putString(DAY, maxOf(previousDay ?: today, today)).putInt(COUNT, count + 1).commit()
    }
}
