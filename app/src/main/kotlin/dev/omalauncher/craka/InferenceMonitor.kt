package dev.omalauncher.craka

import android.os.PowerManager
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import kotlinx.coroutines.delay

@Composable
internal fun InferenceMonitor(close: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("craka-core", android.content.Context.MODE_PRIVATE) }
    var profile by remember { mutableStateOf(coreProfile(context)) }
    val loaded by CorePhoneEngine.loaded.collectAsState()
    val queue by CoreInference.queue.collectAsState()
    val measurements by CoreInference.samples.collectAsState()
    val device by produceState(coreDevice(context)) {
        while (true) {
            value = coreDevice(context)
            delay(2500)
        }
    }
    Dialog(onDismissRequest = close) {
        SurfaceCard(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            CrakaText(stringResource(R.string.assistant_monitor), bold = true, size = 18)
            CrakaText(stringResource(R.string.assistant_monitor_loaded, loaded ?: stringResource(R.string.assistant_monitor_idle)))
            CrakaText(stringResource(R.string.assistant_monitor_queue, queue))
            CrakaText(stringResource(R.string.assistant_ram, Formatter.formatFileSize(context, device.available), Formatter.formatFileSize(context, device.total)))
            CrakaText(stringResource(R.string.assistant_monitor_thermal, device.thermal))
            if (device.battery in 0..100) CrakaText(stringResource(R.string.assistant_battery_level, device.battery))
            if (device.thermal >= PowerManager.THERMAL_STATUS_SEVERE || device.lowMemory) CrakaText(stringResource(R.string.assistant_monitor_throttled), color = Pink)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (choice in CoreProfile.entries) {
                    val label = stringResource(when (choice) {
                        CoreProfile.Eco -> R.string.assistant_monitor_eco
                        CoreProfile.Balanced -> R.string.assistant_monitor_balanced
                        CoreProfile.Performance -> R.string.assistant_monitor_performance
                    })
                    Action(label, highlight = profile == choice) {
                        profile = choice
                        prefs.edit().putString("power", choice.name).apply()
                    }
                }
            }
            for (sample in measurements.take(8)) {
                CrakaText(sample.model, color = Mint, bold = true)
                CrakaText(stringResource(R.string.assistant_monitor_duration, sample.elapsedMs))
                sample.firstMs?.let { CrakaText(stringResource(R.string.assistant_monitor_first, it)) }
                sample.outputTokens?.let { CrakaText(stringResource(R.string.assistant_monitor_tokens, it)) }
                sample.tokensPerSecond?.let { CrakaText(stringResource(R.string.assistant_monitor_rate, it)) }
            }
            Action(stringResource(R.string.craka_close), onClick = close)
        }
    }
}
