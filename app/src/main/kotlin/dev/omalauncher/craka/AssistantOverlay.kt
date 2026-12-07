package dev.omalauncher.craka

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import dev.omalauncher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

class AssistantOverlay : Service() {
    private val manager get() = getSystemService(WindowManager::class.java)
    private val keyguard get() = getSystemService(KeyguardManager::class.java)
    private val prefs by lazy { getSharedPreferences("craka-assistant", Context.MODE_PRIVATE) }
    private var button: ImageButton? = null
    private val scope = CoroutineScope(Dispatchers.Main)
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            button?.let { view ->
                val shown = intent.action != Intent.ACTION_SCREEN_OFF && !keyguard.isKeyguardLocked
                view.visibility = if (shown) View.VISIBLE else View.INVISIBLE
                (view.drawable as? android.graphics.drawable.Animatable)?.let { if (shown) it.start() else it.stop() }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
    }

    override fun onBind(intent: Intent): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = getSystemService(NotificationManager::class.java)
        notification.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.assistant_title), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, AssistantOverlay::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        startForeground(611, Notification.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.assistant_overlay_on))
            .setSmallIcon(R.drawable.ic_craka_tile)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.assistant_overlay_off), stop).build()).build())
        if (button == null) runCatching { attachButton() }.onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    private fun attachButton() {
        val scale = resources.displayMetrics.density
        val size = ((if (prefs.getBoolean("overlay_large", false)) 68 else 52) * scale).roundToInt()
        val frame = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = prefs.getInt("overlay_x", 0)
            y = prefs.getInt("overlay_y", (140 * scale).roundToInt())
            alpha = if (prefs.getBoolean("overlay_dim", false)) .66f else .96f
        }
        fun clamp() {
            val display = resources.displayMetrics
            frame.x = frame.x.coerceIn(0, (display.widthPixels - size).coerceAtLeast(0))
            frame.y = frame.y.coerceIn(0, (display.heightPixels - size).coerceAtLeast(0))
        }
        clamp()
        val bubble = ImageButton(this).apply {
            contentDescription = getString(R.string.assistant_title)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(0xff52709c.toInt(), 0xff172739.toInt())
                setStroke((scale * 1.6f).roundToInt(), 0xffadd8ef.toInt())
            }
            setImageResource(R.drawable.ic_craka_tile)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(size / 8, size / 8, size / 8, size / 8)
            visibility = if (keyguard.isKeyguardLocked) View.INVISIBLE else View.VISIBLE
            setOnClickListener {
                if (!keyguard.isKeyguardLocked) startActivity(Intent(this@AssistantOverlay, AssistantActivity::class.java)
                    .putExtra(AssistantActivity.COMPACT, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
        }
        var x = 0f
        var y = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        bubble.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    x = event.rawX; y = event.rawY
                    startX = frame.x; startY = frame.y; dragged = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - x
                    val dy = event.rawY - y
                    if (abs(dx) + abs(dy) > 8 * scale) dragged = true
                    if (dragged) {
                        frame.x = startX + dx.roundToInt()
                        frame.y = startY + dy.roundToInt()
                        clamp()
                        manager.updateViewLayout(view, frame)
                    }
                }
                MotionEvent.ACTION_UP -> if (dragged) {
                    val width = resources.displayMetrics.widthPixels
                    frame.x = if (frame.x + size / 2 < width / 2) 0 else width - size
                    clamp()
                    manager.updateViewLayout(view, frame)
                    prefs.edit().putInt("overlay_x", frame.x).putInt("overlay_y", frame.y).apply()
                } else view.performClick()
            }
            true
        }
        manager.addView(bubble, frame)
        button = bubble
        scope.launch {
            combine(characterRevision, SenkoPresence.pose) { _, pose -> pose }.collectLatest { pose ->
                val art = withContext(Dispatchers.IO) {
                    if (prefs.getBoolean("character_visible", true))
                        assistantCharacterDrawable(this@AssistantOverlay, pose, !getSystemService(android.os.PowerManager::class.java).isPowerSaveMode && !(application as dev.omalauncher.App).runtime.aura.appearance.reducedMotion)
                    else null
                }
                (bubble.drawable as? android.graphics.drawable.Animatable)?.stop()
                if (art == null) bubble.setImageResource(R.drawable.ic_craka_tile) else bubble.setImageDrawable(art)
                if (bubble.visibility == View.VISIBLE) (art as? android.graphics.drawable.Animatable)?.start()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        button?.let { (it.drawable as? android.graphics.drawable.Animatable)?.stop(); runCatching { manager.removeView(it) } }
        unregisterReceiver(screen)
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "assistant-overlay"
        const val STOP = "io.craka.os.STOP_ASSISTANT_OVERLAY"
    }
}
