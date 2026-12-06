package dev.omalauncher.voice

import org.junit.Assert.*
import org.junit.Test

class SpeechMouthTest {
    @Test fun mapsRussianAndEnglishSpeechShapes() {
        assertEquals(listOf(MouthShape.Closed, MouthShape.Open, MouthShape.Closed, MouthShape.Open),
            speechShapes("мама", "ru-RU"))
        assertEquals(listOf(MouthShape.Tongue, MouthShape.Wide, MouthShape.Rest, MouthShape.Teeth, MouthShape.Smile, MouthShape.Neutral),
            speechShapes("the feet", "en-US"))
    }

    @Test fun digraphsAndSilentLettersDoNotConsumeTwoSlots() {
        assertEquals(listOf(MouthShape.Shush, MouthShape.Smile, MouthShape.Closed),
            speechShapes("sheep", "en"))
        assertEquals(listOf(MouthShape.Closed, MouthShape.Open, MouthShape.Neutral), speechShapes("make", "en"))
        assertEquals(listOf(MouthShape.Closed, MouthShape.Open, MouthShape.Tip), speechShapes("маль", "ru"))
    }

    @Test fun playbackSamplesGateMouthAtSilenceAndEnd() {
        val audio = FloatArray(100) { if (it in 20..79) .1f else 0f }
        val track = AudioMouth("ма", "ru", audio, 1000)
        assertEquals(MouthShape.Rest, track.at(-1))
        assertEquals(MouthShape.Rest, track.at(0))
        assertEquals(MouthShape.Closed, track.at(20))
        assertEquals(MouthShape.Open, track.at(55))
        assertEquals(MouthShape.Rest, track.at(80))
        assertEquals(MouthShape.Rest, track.at(100))
    }
}
