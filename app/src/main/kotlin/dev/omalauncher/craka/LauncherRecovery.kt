package dev.omalauncher.craka

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.MainActivity
import dev.omalauncher.R

internal class LauncherRecovery(context: Context) {
    private val prefs = context.getSharedPreferences("craka-recovery", Context.MODE_PRIVATE)

    fun begin(): Boolean {
        val safe = prefs.getBoolean("manual", false) || prefs.getBoolean("starting", false)
        if (!safe) prefs.edit().putBoolean("starting", true).commit()
        return safe
    }

    fun healthy() {
        prefs.edit().remove("starting").apply()
    }

    fun select(enabled: Boolean) {
        prefs.edit().remove("starting").putBoolean("manual", enabled).commit()
    }

    companion object {
        fun open(context: Context) {
            LauncherRecovery(context).select(true)
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
    }
}

@Composable
internal fun RecoveryHome(startNormal: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Backdrop).safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CrakaText(stringResource(R.string.assistant_safe_mode), size = 25, bold = true)
        CrakaText(stringResource(R.string.assistant_safe_explain), color = Muted)
        Action(stringResource(R.string.assistant_safe_continue), Modifier.fillMaxWidth(), highlight = true, onClick = startNormal)
        Action(stringResource(R.string.assistant_title), Modifier.fillMaxWidth()) { context.startActivity(Intent(context, AssistantActivity::class.java)) }
        Action(stringResource(R.string.craka_home_settings), Modifier.fillMaxWidth()) { showHomeSettings(context) }
    }
}
