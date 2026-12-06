package dev.omalauncher.voice

import java.util.Locale
import kotlin.math.abs

internal enum class MouthShape(val id: String, val weight: Int = 2) {
    Rest("rest", 2), Closed("mbp", 1), Teeth("fv"), Tongue("th"), Tip("l"),
    Open("a", 3), Wide("e", 3), Smile("i", 3), Round("o", 3), SmallRound("u", 3),
    Pucker("w"), Shush("ch"), Sibilant("sz"), Neutral("neutral"),
}

private val russian = mapOf(
    "а" to MouthShape.Open, "о" to MouthShape.Round, "у" to MouthShape.SmallRound,
    "э" to MouthShape.Wide, "е" to MouthShape.Wide, "ё" to MouthShape.Round,
    "ю" to MouthShape.SmallRound, "я" to MouthShape.Open, "и" to MouthShape.Smile, "ы" to MouthShape.Smile,
    "м" to MouthShape.Closed, "б" to MouthShape.Closed, "п" to MouthShape.Closed,
    "в" to MouthShape.Teeth, "ф" to MouthShape.Teeth, "л" to MouthShape.Tip,
    "ш" to MouthShape.Shush, "щ" to MouthShape.Shush, "ч" to MouthShape.Shush, "ж" to MouthShape.Shush,
    "с" to MouthShape.Sibilant, "з" to MouthShape.Sibilant, "ц" to MouthShape.Sibilant,
)

private val english = mapOf(
    "a" to MouthShape.Open, "e" to MouthShape.Wide, "i" to MouthShape.Smile,
    "o" to MouthShape.Round, "u" to MouthShape.SmallRound, "y" to MouthShape.Smile,
    "m" to MouthShape.Closed, "b" to MouthShape.Closed, "p" to MouthShape.Closed,
    "f" to MouthShape.Teeth, "v" to MouthShape.Teeth, "l" to MouthShape.Tip,
    "w" to MouthShape.Pucker, "r" to MouthShape.Pucker, "s" to MouthShape.Sibilant, "z" to MouthShape.Sibilant,
    "sh" to MouthShape.Shush, "ch" to MouthShape.Shush, "zh" to MouthShape.Shush,
    "th" to MouthShape.Tongue, "ph" to MouthShape.Teeth, "wh" to MouthShape.Pucker,
    "ee" to MouthShape.Smile, "ea" to MouthShape.Smile, "oo" to MouthShape.SmallRound,
    "oh" to MouthShape.Round, "ck" to MouthShape.Neutral, "ng" to MouthShape.Neutral,
)

internal fun speechShapes(text: String, language: String): List<MouthShape> = buildList {
    val source = text.lowercase(Locale.ROOT)
    val englishVoice = !language.startsWith("ru", ignoreCase = true)
    var index = 0
    while (index < source.length) {
        val letter = source[index]
        val next = source.getOrNull(index + 1)
        val pair = next?.let { "$letter$it" }
        val digraph = if (englishVoice) english[pair] else null
        val shape = when {
            digraph != null -> digraph
            letter == 'ъ' || letter == 'ь' -> null
            letter.isWhitespace() || letter in ",.!?;:…–—" -> MouthShape.Rest
            letter == 'e' && index > 1 && source[index - 1].isLetter() &&
                (next == null || !next.isLetter()) && source[index - 1] !in "aeiou" &&
                source[index - 2] in "aeiou" -> null
            else -> russian[letter.toString()] ?: english[letter.toString()] ?: MouthShape.Neutral.takeIf { letter.isLetterOrDigit() }
        }
        if (shape != null && (shape != MouthShape.Rest || lastOrNull() != shape)) add(shape)
        index += if (digraph != null) 2 else 1
    }
}

internal data class MouthCue(val at: Int, val shape: MouthShape)

internal fun mouthCues(shapes: List<MouthShape>, duration: Int): List<MouthCue> {
    val total = shapes.sumOf { it.weight }
    var consumed = 0
    return shapes.map { shape ->
        MouthCue((duration.toLong() * consumed / total).toInt(), shape).also { consumed += shape.weight }
    }
}

internal class AudioMouth(text: String, language: String, audio: FloatArray, rate: Int) {
    private val frameSize = (rate / 50).coerceAtLeast(1)
    private val length = audio.size
    private val cues = mouthCues(speechShapes(text, language), length)
    private val silent = BooleanArray((audio.size + frameSize - 1) / frameSize) { window ->
        val start = window * frameSize
        val end = minOf(start + frameSize, audio.size)
        var peak = 0f
        for (frame in start until end step 4) peak = maxOf(peak, abs(audio[frame]))
        peak < .012f
    }

    fun at(frame: Long): MouthShape {
        if (frame !in 0 until length.toLong() || silent[(frame / frameSize).toInt()]) return MouthShape.Rest
        val boundary = cues.binarySearchBy(frame.toInt(), selector = MouthCue::at)
        val index = if (boundary < 0) -boundary - 2 else boundary
        return cues.getOrNull(index)?.shape ?: MouthShape.Neutral
    }
}
