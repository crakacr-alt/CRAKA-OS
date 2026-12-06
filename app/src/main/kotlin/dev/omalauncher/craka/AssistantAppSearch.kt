package dev.omalauncher.craka

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import dev.omalauncher.R
import java.util.Locale

internal data class AssistantApp(
    val label: String,
    val packageName: String,
    val activityName: String,
    val names: List<String> = emptyList(),
)

internal data class AssistantAppMatch(val app: AssistantApp, val score: Int)

private val appRequest = Regex(
    "^(?:открой|запусти|open|launch|start)\\s+(?:(?:приложение|app)\\s+)?(.{1,80})$",
    RegexOption.IGNORE_CASE,
)
private val appName = Regex("[\\p{L}\\p{N}][\\p{L}\\p{N} ._&+'’()\\-]{0,79}")

internal fun explicitAppRequest(input: String): AssistantCommand.OpenApp? {
    if (input.any(Char::isISOControl)) return null
    val raw = appRequest.matchEntire(input.trim())?.groupValues?.get(1) ?: return null
    val name = normalizeAssistantText(raw.trim().removeSurrounding("\"").removeSurrounding("«", "»"))
    if (name in setOf("app", "приложение", "настройки приложения") || name.startsWith("app settings for ")) return null
    return name.takeIf(appName::matches)?.let { AssistantCommand.OpenApp(it) }
}

private fun compactName(input: String): String =
    normalizeAssistantText(input).filter(Char::isLetterOrDigit).take(100)

private val cyrillic = mapOf(
    'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e",
    'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l",
    'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s",
    'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch",
    'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e",
    'ю' to "yu", 'я' to "ya",
)

private fun variants(input: String): Set<String> {
    val compact = compactName(input)
    if (compact.isEmpty()) return emptySet()
    return setOf(compact, buildString { compact.forEach { append(cyrillic[it] ?: it.toString()) } })
        .filter(String::isNotEmpty).toSet()
}

private const val englishKeyboard = "qwertyuiop[]asdfghjkl;'zxcvbnm,."
private const val russianKeyboard = "йцукенгшщзхъфывапролджэячсмитьбю"

private fun alternateKeyboard(input: String): String? {
    val text = normalizeAssistantText(input)
    val letters = text.filter(Char::isLetter)
    if (letters.length < 3) return null
    val (from, to) = when {
        letters.all { it in englishKeyboard } -> englishKeyboard to russianKeyboard
        letters.all { it in russianKeyboard } -> russianKeyboard to englishKeyboard
        else -> return null
    }
    return buildString {
        for (char in text) {
            val index = from.indexOf(char)
            append(if (index < 0) char else to[index])
        }
    }
}

private fun editDistance(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val next = IntArray(b.length + 1)
        next[0] = i + 1
        for (j in b.indices) {
            next[j + 1] = minOf(next[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
        }
        previous = next
    }
    return previous.last()
}

internal fun rankAssistantApps(query: String, apps: List<AssistantApp>): List<AssistantAppMatch> {
    val keys = variants(query)
    if (keys.isEmpty()) return emptyList()
    val keyboardNames = alternateKeyboard(query)?.let(::variants).orEmpty()
    val alias = assistantAppAlias(query)
    val ranked = apps.distinctBy { it.packageName to it.activityName }.mapNotNull { app ->
        var score = if (alias == app.packageName || normalizeAssistantText(query) == app.packageName.lowercase(Locale.ROOT)) 100 else 0
        val names = (listOf(app.label) + app.names).flatMap(::variants).distinct()
        for (key in keys) for (name in names) {
            val value = when {
                key == name -> 100
                key.length >= 2 && name.startsWith(key) -> 85
                key.length >= 3 && key in name -> 75
                key.length >= 4 && kotlin.math.abs(key.length - name.length) <= if (key.length >= 7) 2 else 1 ->
                    if (editDistance(key, name) <= if (key.length >= 7) 2 else 1) 60 else 0
                else -> 0
            }
            score = maxOf(score, value)
        }
        if (names.any { it in keyboardNames }) score = maxOf(score, 80)
        if (score == 0) null else AssistantAppMatch(app, score)
    }.sortedWith(compareByDescending<AssistantAppMatch> { it.score }
        .thenBy { normalizeAssistantText(it.app.label) }.thenBy { it.app.packageName }.thenBy { it.app.activityName })
    return if (ranked.firstOrNull()?.score == 100) ranked.takeWhile { it.score == 100 }.take(12) else ranked.take(12)
}

internal fun assistantAppChoiceNumber(input: String): Int? {
    val text = normalizeAssistantText(input).replace(Regex("^(?:номер|вариант|выбери|number|option|choose) "), "")
    text.toIntOrNull()?.let { return it }
    return when (text) {
        "первый", "первое", "первая", "один", "first", "one" -> 1
        "второй", "второе", "вторая", "два", "second", "two" -> 2
        "третий", "третье", "третья", "три", "third", "three" -> 3
        "четвертый", "четвертое", "четыре", "fourth", "four" -> 4
        "пятый", "пятое", "пять", "fifth", "five" -> 5
        "шестой", "шестое", "шесть", "sixth", "six" -> 6
        "седьмой", "седьмое", "семь", "seventh", "seven" -> 7
        "восьмой", "восьмое", "восемь", "eighth", "eight" -> 8
        "девятый", "девятое", "девять", "ninth", "nine" -> 9
        "десятый", "десятое", "десять", "tenth", "ten" -> 10
        "одиннадцать", "одиннадцатый", "eleven", "eleventh" -> 11
        "двенадцать", "двенадцатый", "twelve", "twelfth" -> 12
        else -> null
    }
}

internal fun installedAssistantApps(context: Context): List<AssistantApp> {
    val manager = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return manager.queryIntentActivities(launcher, 0).mapNotNull { entry ->
        val activity = entry.activityInfo ?: return@mapNotNull null
        if (!activity.enabled || !activity.applicationInfo.enabled || !activity.exported) return@mapNotNull null
        val label = entry.loadLabel(manager).toString().ifBlank { activity.packageName }
        val labelResource = entry.labelRes.takeIf { it != 0 } ?: activity.labelRes.takeIf { it != 0 }
            ?: activity.applicationInfo.labelRes
        val alternate = if (labelResource == 0 || entry.nonLocalizedLabel != null || activity.nonLocalizedLabel != null) emptyList() else {
            runCatching {
                val appContext = context.createPackageContext(activity.packageName, 0)
                listOf(Locale.ENGLISH, Locale.forLanguageTag("ru")).mapNotNull { locale ->
                    runCatching {
                        val configuration = Configuration(appContext.resources.configuration).apply { setLocale(locale) }
                        appContext.createConfigurationContext(configuration).getText(labelResource).toString()
                    }.getOrNull()
                }
            }.getOrDefault(emptyList())
        }
        AssistantApp(label, activity.packageName, activity.name, alternate)
    }
}

internal fun launchAssistantApp(context: Context, app: AssistantApp, settings: Boolean): String = try {
    val component = ComponentName(app.packageName, app.activityName)
    val activity = context.packageManager.getActivityInfo(component, 0)
    check(activity.enabled && activity.applicationInfo.enabled && activity.exported)
    val intent = if (settings) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null))
        else Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(component)
    context.startActivity(intent)
    context.getString(R.string.assistant_done)
} catch (_: Exception) {
    context.getString(R.string.assistant_app_missing, app.label)
}
