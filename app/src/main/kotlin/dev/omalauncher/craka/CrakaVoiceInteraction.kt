package dev.omalauncher.craka

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dev.omalauncher.voice.ParakeetModel
import dev.omalauncher.voice.Speech
import java.util.Locale

class CrakaVoiceInteraction : VoiceInteractionService()

class CrakaVoiceSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = SenkoVoiceSession(this)
}

class CrakaRecognitionService : RecognitionService() {
    private var active: Speech? = null
    private var callback: Callback? = null
    private val handler = Handler(Looper.getMainLooper())
    private var timeout: Runnable? = null
    private fun clearTimeout() { timeout?.let(handler::removeCallbacks); timeout = null }

    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        if (active != null) { listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY); return }
        val locale = recognizerIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)?.let(Locale::forLanguageTag)
            ?: Locale.getDefault()
        if (!ParakeetModel.used(this, locale)) {
            listener.error(if (ParakeetModel.speaks(locale)) SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE else SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED)
            return
        }
        val speech = Speech(this) { locale }
        callback = listener
        active = speech
        speech.start(hold = false, quietStop = 1700, waitStop = 10_000) { text ->
            if (active === speech) {
                clearTimeout()
                active = null
                callback = null
                if (text.isBlank()) runCatching { listener.error(SpeechRecognizer.ERROR_NO_MATCH) }
                else runCatching { listener.results(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }) }
            }
        }
        if (speech.error != null) {
            reset()
            listener.error(SpeechRecognizer.ERROR_AUDIO)
        } else {
            listener.readyForSpeech(Bundle())
            if (active === speech) {
                timeout = Runnable {
                    if (active === speech) {
                        reset()
                        runCatching { listener.error(SpeechRecognizer.ERROR_SPEECH_TIMEOUT) }
                    }
                }.also { handler.postDelayed(it, 25_000) }
            }
        }
    }

    override fun onStopListening(listener: Callback) {
        if (callback === listener) active?.stop()
    }

    override fun onCancel(listener: Callback) {
        if (callback === listener) reset()
    }

    override fun onDestroy() {
        reset()
        super.onDestroy()
    }

    private fun reset() {
        clearTimeout()
        val previous = active
        active = null
        callback = null
        previous?.cancel()
    }
}
