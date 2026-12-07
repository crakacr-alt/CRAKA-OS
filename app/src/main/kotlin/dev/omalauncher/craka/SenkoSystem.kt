package dev.omalauncher.craka

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.voice.ParakeetModel
import dev.omalauncher.voice.SupertonicModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

internal enum class AssistantBinding { Unavailable, NotSelected, WaitingForService, Active }

internal fun assistantBinding(available: Boolean, held: Boolean, service: Boolean): AssistantBinding =
    when {
        service -> AssistantBinding.Active
        !available -> AssistantBinding.Unavailable
        !held -> AssistantBinding.NotSelected
        else -> AssistantBinding.WaitingForService
    }

internal const val SENKO_LAST_SESSION = "senko_last_native_session"
private const val TEST_CHANNEL = "senko_diagnostic_test"
private const val TEST_NOTIFICATION = 619

internal fun senkoNotificationAllowed(enabled: Boolean, sdk: Int, granted: Boolean, channelBlocked: Boolean): Boolean =
    enabled && (sdk < 33 || granted) && !channelBlocked

private fun notificationAllowed(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    val blocked = manager.getNotificationChannel(TEST_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
    return senkoNotificationAllowed(manager.areNotificationsEnabled(), Build.VERSION.SDK_INT,
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED, blocked)
}

private fun postTestNotification(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(TEST_CHANNEL, context.getString(R.string.craka_system_test_channel), NotificationManager.IMPORTANCE_DEFAULT))
    if (!notificationAllowed(context)) return false
    if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
    val intent = Intent(context, AssistantActivity::class.java).putExtra(AssistantActivity.COMPACT, true)
    val open = PendingIntent.getActivity(context, TEST_NOTIFICATION, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    return runCatching {
        @Suppress("DEPRECATION")
        manager.notify(TEST_NOTIFICATION, Notification.Builder(context, TEST_CHANNEL)
            .setSmallIcon(R.drawable.ic_craka_tile)
            .setContentTitle(context.getString(R.string.assistant_title))
            .setContentText(context.getString(R.string.craka_system_test_message))
            .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build())
        true
    }.getOrDefault(false)
}

private data class SenkoReadiness(
    val binding: AssistantBinding,
    val microphone: Boolean,
    val recognizer: Boolean,
    val supertonic: Boolean,
    val model: String?,
    val linux: Boolean,
    val notifications: Boolean,
    val overlay: Boolean,
    val lastSession: Long,
)

private fun readSenkoReadiness(context: Context, runtime: Runtime): SenkoReadiness {
    val roles = context.getSystemService(RoleManager::class.java)
    val prefs = senkoPrefs(context)
    val locale = Locale.forLanguageTag(if (prefs.getBoolean("russian", Locale.getDefault().language == "ru")) "ru-RU" else "en-US")
    val active = VoiceInteractionService.isActiveService(context, ComponentName(context, CrakaVoiceInteraction::class.java))
    val settings = readModelSettings(context)
    val installed = if (settings.onPhone) CoreModels.all(context).firstOrNull { it.id == settings.model && it.installed(runtime.proot) } else null
    return SenkoReadiness(
        assistantBinding(roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT), roles.isRoleHeld(RoleManager.ROLE_ASSISTANT), active),
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        ParakeetModel.used(context, locale) || (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)),
        SupertonicModel.used(context, locale.language), installed?.name, runtime.linuxRunning,
        notificationAllowed(context), Settings.canDrawOverlays(context), prefs.getLong(SENKO_LAST_SESSION, 0L))
}

@Composable
internal fun SenkoSystemScreen(runtime: Runtime) {
    val context = LocalContext.current
    val roles = context.getSystemService(RoleManager::class.java)
    var resumed by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var testResult by remember { mutableStateOf<Boolean?>(null) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        revision++
        onPauseOrDispose { resumed = false }
    }
    val readiness by produceState<SenkoReadiness?>(null, resumed, revision) {
        if (resumed) {
            value = null
            value = withContext(Dispatchers.IO) { runCatching { readSenkoReadiness(context, runtime) }.getOrNull() }
        }
    }
    val roleRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { revision++ }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++ }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++ }
    fun open(intent: Intent) { runCatching { context.startActivity(intent) } }
    fun appSettings() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    val notificationSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        CrakaText(stringResource(R.string.craka_system_intro), color = Muted)
        val state = readiness
        if (state == null) CrakaText(stringResource(R.string.craka_system_checking), color = Muted)
        else {
            SurfaceCard(Modifier.fillMaxWidth()) {
                val bindingText = when (state.binding) {
                    AssistantBinding.Active -> R.string.craka_system_active
                    AssistantBinding.Unavailable -> R.string.craka_system_role_unavailable
                    AssistantBinding.NotSelected -> R.string.craka_system_not_selected
                    AssistantBinding.WaitingForService -> R.string.craka_system_service_pending
                }
                CrakaText(stringResource(bindingText), color = if (state.binding == AssistantBinding.Active) Mint else Muted, bold = true)
                CrakaText(stringResource(R.string.craka_system_last_session, if (state.lastSession > 0) java.text.DateFormat.getDateTimeInstance().format(java.util.Date(state.lastSession)) else "—"), color = Muted, size = 12)
                if (state.binding == AssistantBinding.NotSelected) Action(stringResource(R.string.assistant_assign)) {
                    runCatching { roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)) }
                        .onFailure { open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
                }
                Action(stringResource(R.string.craka_system_default_apps)) { open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            }
            SystemCheck(R.string.permissions_mic, state.microphone)
            if (!state.microphone) Action(stringResource(R.string.assistant_mic_grant)) { microphone.launch(Manifest.permission.RECORD_AUDIO) }
            SystemCheck(R.string.craka_system_recognizer, state.recognizer)
            SystemCheck(R.string.craka_system_supertonic, state.supertonic)
            CrakaText(stringResource(R.string.craka_system_voice_note), color = Muted, size = 12)
            SystemCheck(R.string.craka_system_model, state.model != null)
            state.model?.let { CrakaText(it, color = Muted, size = 12) }
            SystemCheck(R.string.craka_linux, state.linux)
            Action(stringResource(R.string.craka_setup_install)) { CrakaActivity.open(context, CrakaActivity.SETUP) }
            Action(stringResource(R.string.craka_system_voice_settings)) {
                open(Intent(context, AssistantActivity::class.java).putExtra(AssistantActivity.SESSION_SETTINGS, true))
            }
            SystemCheck(R.string.permissions_notifications, state.notifications)
            if (!state.notifications) Action(stringResource(R.string.craka_system_notification_settings)) {
                if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    notification.launch(Manifest.permission.POST_NOTIFICATIONS)
                else open(notificationSettings)
            }
            Action(stringResource(R.string.craka_system_test_notification), enabled = state.notifications) { testResult = postTestNotification(context); revision++ }
            testResult?.let { CrakaText(stringResource(if (it) R.string.craka_system_test_posted else R.string.craka_system_test_failed), color = if (it) Mint else Pink) }
            SystemCheck(R.string.craka_system_overlay, state.overlay)
            if (!state.overlay) Action(stringResource(R.string.craka_system_overlay)) {
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)))
            }
        }
        Action(stringResource(R.string.assistant_app_permissions), onClick = ::appSettings)
        Action(stringResource(R.string.craka_system_refresh)) { revision++ }
    }
}

@Composable
private fun SystemCheck(label: Int, ready: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CrakaText(if (ready) "[OK]" else "[--]", color = if (ready) Mint else Muted, mono = true, bold = true)
        CrakaText(stringResource(label), Modifier.weight(1f), size = 13)
    }
}
