package dev.omalauncher.craka

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.system.hasPermission
import dev.omalauncher.voice.Speech

@Composable
internal fun ConsoleVoice(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onStatus: ((String?, Boolean) -> Unit)? = null,
    onText: (String) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val speech = remember(context) { Speech(context.applicationContext) }
    val receive by rememberUpdatedState(onText)
    fun listen() {
        speech.start(hold = true, quietStop = 2400L, waitStop = 7000L) { heard ->
            val text = heard.replace(Regex("[\\p{Cc}]+"), " ").trim()
            if (text.isNotBlank()) receive(text)
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else speech.error = resources.getString(R.string.prompt_speech_mic_permission)
    }
    DisposableEffect(speech) { onDispose { speech.cancel() } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Action(
            stringResource(if (speech.listening) R.string.craka_console_stop_voice else R.string.craka_console_voice),
            highlight = speech.listening, enabled = enabled || speech.listening,
        ) {
            when {
                speech.listening -> speech.stop()
                context.hasPermission(Manifest.permission.RECORD_AUDIO) -> listen()
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        val failed = speech.error != null
        val status = speech.error ?: if (speech.listening && speech.text.isNotBlank()) speech.text else null
        LaunchedEffect(status, failed) { onStatus?.invoke(status, failed) }
        if (onStatus == null) status?.let { CrakaText(it, color = if (failed) Pink else Mint, mono = true, size = 11, maxLines = 2) }
    }
}
