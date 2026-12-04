package dev.omalauncher.craka

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.omalauncher.BuildConfig
import dev.omalauncher.R
import dev.omalauncher.Runtime

@Composable
internal fun CommunityUpdateCard(runtime: Runtime) {
    val updates = runtime.launcherUpdates
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        updates.onResult(it.resultCode)
    }
    var requested by rememberSaveable { mutableStateOf(false) }
    SurfaceCard(Modifier.fillMaxWidth()) {
        val version = updates.version
        CrakaText("CRAKA OS " + BuildConfig.VERSION_NAME, bold = true, color = Mint)
        Action(stringResource(R.string.craka_auto_updates), Modifier.fillMaxWidth(), enabled = !updates.checking) {
            requested = true
            updates.check(force = true)
        }
        when {
            updates.checking -> CrakaText(stringResource(R.string.craka_wait), color = Muted)
            updates.failed -> CrakaText(stringResource(R.string.craka_auto_update_error), color = Pink)
            updates.available && version != null -> {
                CrakaText(stringResource(R.string.craka_auto_new_update, BuildConfig.VERSION_NAME, version), color = Muted)
                Action(stringResource(R.string.craka_auto_open_release), Modifier.fillMaxWidth(), highlight = true) { updates.start(launcher) }
            }
            requested -> CrakaText(stringResource(R.string.craka_auto_update_current), color = Muted)
        }
    }
}
