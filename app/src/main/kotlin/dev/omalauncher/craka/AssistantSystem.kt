package dev.omalauncher.craka

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.KeyEvent
import dev.omalauncher.MainActivity
import dev.omalauncher.R
import dev.omalauncher.Runtime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date
import kotlin.math.roundToInt

internal suspend fun executeAssistantCommand(context: Context, runtime: Runtime, command: AssistantCommand): String {
    fun start(action: String) = context.startActivity(Intent(action))
    fun result(id: Int, vararg args: Any) = context.getString(id, *args)
    return try {
        when (command) {
            AssistantCommand.Page.Settings -> start(Settings.ACTION_SETTINGS)
            AssistantCommand.Page.Wifi -> start(Settings.Panel.ACTION_WIFI)
            AssistantCommand.Page.Bluetooth -> start(Settings.ACTION_BLUETOOTH_SETTINGS)
            AssistantCommand.Page.Mobile -> start(Settings.ACTION_WIRELESS_SETTINGS)
            AssistantCommand.Page.Saver -> start(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            AssistantCommand.Page.Files -> runtime.openFiles()
            AssistantCommand.Page.Terminal -> runtime.terminal(null, result(R.string.craka_terminal))
            AssistantCommand.Page.Aura -> CrakaActivity.open(context, CrakaActivity.AURA)
            AssistantCommand.Page.Browser -> context.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER))
            AssistantCommand.Page.System -> return result(R.string.craka_device_info, android.os.Build.MODEL, android.os.Build.VERSION.RELEASE,
                Formatter.formatFileSize(context, StatFs(context.filesDir.path).availableBytes), Formatter.formatFileSize(context, coreDevice(context).available))
            AssistantCommand.Page.Workspace -> MainActivity.openWorkspace(context, null)
            AssistantCommand.Page.LinuxWorkspace -> MainActivity.openLinuxWorkspace(context)
            AssistantCommand.Page.AndroidHome -> openAndroidHome(context)
            AssistantCommand.Info.Applications -> {
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val manager = context.packageManager
                return manager.queryIntentActivities(launcher, 0).map { it.loadLabel(manager).toString() }
                    .distinct().sorted().take(60).joinToString(", ")
            }
            is AssistantCommand.Note -> {
                if (looksLikeSecret(command.text)) return result(R.string.assistant_memory_secret)
                withContext(Dispatchers.IO) {
                    CoreStore(context).use { it.saveNote(command.text.take(60).filterNot(Char::isISOControl), command.text) }
                }
            }
            is AssistantCommand.Calculate -> {
                val (lhs, op, rhs) = command
                val number = when (op) {
                    '+' -> lhs + rhs
                    '-' -> lhs - rhs
                    '*', '×' -> lhs * rhs
                    '/', '÷' -> if (rhs == 0L) return result(R.string.assistant_divide_zero) else lhs.toDouble() / rhs
                    else -> return result(R.string.assistant_unavailable)
                }
                return java.text.NumberFormat.getNumberInstance().apply { maximumFractionDigits = 10 }.format(number)
            }
            AssistantCommand.Info.Time -> return DateFormat.getTimeFormat(context).format(Date())
            AssistantCommand.Info.Date -> return DateFormat.getLongDateFormat(context).format(Date())
            AssistantCommand.Info.Battery -> {
                val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                val temperature = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
                if (level < 0 || scale <= 0) return result(R.string.assistant_unavailable)
                val percent = (100.0 * level / scale).roundToInt()
                return if (temperature == Int.MIN_VALUE) result(R.string.assistant_battery_level, percent)
                else result(R.string.assistant_battery, percent, temperature / 10.0)
            }
            AssistantCommand.Info.Memory -> {
                val info = ActivityManager.MemoryInfo()
                context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
                return result(R.string.assistant_ram, Formatter.formatFileSize(context, info.availMem), Formatter.formatFileSize(context, info.totalMem))
            }
            AssistantCommand.Info.Storage -> return result(R.string.assistant_storage, Formatter.formatFileSize(context, StatFs(context.filesDir.path).availableBytes))
            is AssistantCommand.Torch -> {
                val camera = context.getSystemService(CameraManager::class.java)
                val id = camera.cameraIdList.firstOrNull {
                    camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                } ?: return result(R.string.assistant_unavailable)
                camera.setTorchMode(id, command.enabled)
            }
            is AssistantCommand.Volume -> {
                require(command.percent in 0..100)
                val audio = context.getSystemService(AudioManager::class.java)
                val min = audio.getStreamMinVolume(AudioManager.STREAM_MUSIC)
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val level = min + ((max - min) * command.percent / 100.0).roundToInt()
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI)
            }
            is AssistantCommand.Brightness -> {
                require(command.percent in 0..100)
                if (!Settings.System.canWrite(context)) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    return result(R.string.assistant_brightness_permission)
                }
                val level = (255 * command.percent / 100.0).roundToInt().coerceAtLeast(1)
                if (!Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, level)) {
                    return result(R.string.assistant_unavailable)
                }
            }
            is AssistantCommand.Media -> {
                val key = when (command) {
                    AssistantCommand.Media.Play -> KeyEvent.KEYCODE_MEDIA_PLAY
                    AssistantCommand.Media.Pause -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    AssistantCommand.Media.Next -> KeyEvent.KEYCODE_MEDIA_NEXT
                    AssistantCommand.Media.Previous -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                }
                val audio = context.getSystemService(AudioManager::class.java)
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                return result(R.string.assistant_media_sent)
            }
            is AssistantCommand.VideoSearch -> {
                require(command.query.isNotBlank() && command.query.length <= 200 && command.query.none(Char::isISOControl))
                val uri = Uri.Builder().scheme("https").authority("www.youtube.com").path("/results")
                    .appendQueryParameter("search_query", command.query).build()
                val videoIntent = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.youtube")
                try {
                    context.startActivity(videoIntent)
                } catch (_: android.content.ActivityNotFoundException) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                }
            }
            is AssistantCommand.OpenApp -> {
                val manager = context.packageManager
                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val matches = manager.queryIntentActivities(launcher, 0).filter {
                    normalizeAssistantText(it.loadLabel(manager).toString()) == command.name
                }.distinctBy { it.activityInfo.packageName }
                if (matches.size > 1) return result(R.string.assistant_app_missing, command.name)
                val pkg = matches.singleOrNull()?.activityInfo?.packageName
                    ?: assistantAppAlias(command.name)?.takeIf { manager.getLaunchIntentForPackage(it) != null }
                    ?: return result(R.string.assistant_app_missing, command.name)
                val launch = if (command.settings) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                    else manager.getLaunchIntentForPackage(pkg) ?: return result(R.string.assistant_app_missing, command.name)
                context.startActivity(launch)
            }
            is AssistantCommand.Alarm -> {
                require(command.hour in 0..23 && command.minute in 0..59)
                context.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, command.hour).putExtra(AlarmClock.EXTRA_MINUTES, command.minute))
                return result(R.string.assistant_clock_opened)
            }
            is AssistantCommand.Timer -> {
                require(command.seconds in 1..86400)
                context.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, command.seconds))
                return result(R.string.assistant_clock_opened)
            }
        }
        result(R.string.assistant_done)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        result(R.string.assistant_unavailable)
    }
}
