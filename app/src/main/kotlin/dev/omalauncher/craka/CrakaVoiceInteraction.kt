package dev.omalauncher.craka

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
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
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = CrakaVoiceSession(this)
}

private class CrakaVoiceSession(private val app: Context) : VoiceInteractionSession(app) {
    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        setUiEnabled(false)
        setDisabledShowContext(SHOW_WITH_ASSIST or SHOW_WITH_SCREENSHOT)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(app, AssistantActivity::class.java).setAction(Intent.ACTION_ASSIST)
            .putExtra(AssistantActivity.COMPACT, true)
        if (Build.VERSION.SDK_INT >= 34) startAssistantActivity(intent, Bundle()) else startVoiceActivity(intent)
    }
}

class CrakaRecognitionService : RecognitionService() {
    private var active: Speech? = null
    private var callback: Callback? = null

    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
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
                active = null
                callback = null
                if (text.isBlank()) runCatching { listener.error(SpeechRecognizer.ERROR_NO_MATCH) }
                else runCatching { listener.results(Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }) }
            }
        }
        if (speech.error != null) {
            reset()
            listener.error(SpeechRecognizer.ERROR_AUDIO)
        } else listener.readyForSpeech(Bundle())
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
        active?.cancel()
        active = null
        callback = null
    }
}
