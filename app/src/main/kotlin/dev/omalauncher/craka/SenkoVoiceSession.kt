package dev.omalauncher.craka

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Animatable
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.service.voice.VoiceInteractionSession
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.format.Formatter
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.*
import dev.omalauncher.App
import dev.omalauncher.voice.ParakeetModel
import dev.omalauncher.voice.Speech
import dev.omalauncher.voice.MouthShape
import dev.omalauncher.voice.speechShapes
import dev.omalauncher.voice.mouthCues
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.*

internal fun senkoGreeting(hour: Int, name: String, ru: Boolean): String {
    val greeting = when (hour) {
        in 5..11 -> if (ru) "Доброе утро" else "Good morning"
        in 12..17 -> if (ru) "Добрый день" else "Good afternoon"
        in 18..22 -> if (ru) "Добрый вечер" else "Good evening"
        else -> if (ru) "Доброй ночи" else "Good night"
    }
    return greeting + (if (name.isBlank()) "" else ", " + name.trim()) + "!"
}

@SuppressLint("SetTextI18n")
internal class SenkoVoiceSession(private val app: Context) : VoiceInteractionSession(app) {
    private val prefs = app.getSharedPreferences("craka-assistant", Context.MODE_PRIVATE)
    private val runtime get() = (app.applicationContext as App).runtime
    private val ru get() = prefs.getBoolean("russian", Locale.getDefault().language == "ru")
    private val language get() = if (ru) "ru-RU" else "en-US"
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val conversation = SenkoConversation()
    private var generation: Job? = null
    private var artJob: Job? = null
    private var androidMouthJob: Job? = null
    private var recognizer: SpeechRecognizer? = null
    private var parakeet: Speech? = null
    private var tts: TextToSpeech? = null
    private var voiceTicket = 0L
    private var voiceJob: Job? = null
    private var localVoiceOwned = false
    private var recognitionJob: Job? = null
    private var portraitMotion: android.animation.ObjectAnimator? = null
    private val resetPose = Runnable {
        if (visible && pose in setOf(CharacterPose.Play, CharacterPose.Jump, CharacterPose.Laugh, CharacterPose.Sit, CharacterPose.Cry)) state(CharacterPose.Idle, tr("ГОТОВА", "READY"))
    }
    private var visible = false
    private var expanded = false
    private var pose = CharacterPose.Idle
    private var spoken = false
    private var conversationActive = false
    private val resumeConversation = Runnable {
        if (visible && conversationActive && generation == null && recognizer == null && parakeet == null) listen()
    }
    private var responseEmotion = CharacterPose.Idle
    private var lastGreeting = ""
    private lateinit var root: FrameLayout
    private lateinit var sheet: LinearLayout
    private lateinit var title: TextView
    private lateinit var status: TextView
    private lateinit var reply: TextView
    private lateinit var portrait: ImageView
    private lateinit var missingArt: TextView
    private lateinit var input: EditText
    private lateinit var waveform: LinearLayout
    private lateinit var details: LinearLayout
    private lateinit var metrics: TextView
    private lateinit var mic: TextView
    private lateinit var expand: TextView
    private val cyan = Color.rgb(32, 213, 231)
    private val white = Color.rgb(244, 247, 251)
    private val muted = Color.rgb(167, 180, 199)
    private fun tr(r: String, e: String) = if (ru) r else e
    private fun dp(n: Int) = (n * app.resources.displayMetrics.density + .5f).toInt()
    private fun bg(fill: Int, border: Int = 0, radius: Int = 3) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(radius).toFloat()
        if (border != 0) setStroke(dp(1), border)
    }
    private fun label(text: String, size: Float = 14f, color: Int = white) = TextView(app).apply {
        this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER_VERTICAL; typeface = android.graphics.Typeface.MONOSPACE
    }
    private fun col() = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(app).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.addWeighted(v: View) = addView(v, LinearLayout.LayoutParams(0, -2, 1f))
    private fun action(text: String, compact: Boolean = false, onTap: () -> Unit) = label(if (compact) "[$text]" else "[ $text ]", 13f).apply {
        gravity = Gravity.CENTER; minHeight = dp(48)
        val horizontalPadding = dp(if (compact) 2 else 6)
        setPadding(horizontalPadding, dp(6), horizontalPadding, dp(6))
        if (compact) {
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        background = bg(Color.TRANSPARENT)
        isClickable = true; isFocusable = true; setOnClickListener { onTap() }
    }
    private fun addActions(parent: LinearLayout, items: List<Pair<String, () -> Unit>>) {
        val line = row()
        items.forEachIndexed { index, item ->
            val lp = LinearLayout.LayoutParams(0, -2, 1f)
            if (index > 0) lp.marginStart = dp(6)
            line.addView(action(item.first, onTap = item.second), lp)
        }
        parent.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        setUiEnabled(true)
        setDisabledShowContext(SHOW_WITH_ASSIST or SHOW_WITH_SCREENSHOT)
    }

    override fun onCreateContentView(): View {
        root = FrameLayout(app).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { hide() }
        }
        sheet = col().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(12, 27, 38), Color.rgb(15, 23, 37), Color.rgb(8, 41, 49))).apply {
                cornerRadius = dp(4).toFloat(); setStroke(dp(1), Color.rgb(44, 113, 127))
            }
            setPadding(dp(14), dp(8), dp(14), dp(12)); isClickable = true; isFocusableInTouchMode = true
        }
        root.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        expand = action(tr("⌃  Развернуть", "⌃  Expand")) { toggle() }
        var down = 0f
        expand.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { down = event.rawY; false }
                MotionEvent.ACTION_UP -> {
                    val delta = event.rawY - down
                    if (kotlin.math.abs(delta) > dp(35)) {
                        if (delta < 0 && !expanded || delta > 0 && expanded) toggle()
                        else if (delta > 0) hide()
                        true
                    } else false
                }
                else -> false
            }
        }
        sheet.addView(expand)
        val scroll = ScrollView(app).apply { isFillViewport = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val content = col()
        scroll.addView(content)
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, -2))
        val header = row()
        status = label("● SENKO-SAN", 12f, cyan)
        header.addWeighted(status)
        header.addView(action("⚙", compact = true) { openSettings() }.apply { contentDescription = tr("Настройки Senko-san", "Senko-san settings") }, LinearLayout.LayoutParams(dp(48), -2))
        header.addView(action("×", compact = true) { hide() }.apply { contentDescription = tr("Закрыть", "Close") }, LinearLayout.LayoutParams(dp(48), -2))
        content.addView(header)
        val hero = col()
        val words = col()
        title = label("", 23f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) }
        reply = label("", 15f, muted).apply { setTextIsSelectable(true) }
        words.addView(title); words.addView(reply)
        waveform = row()
        repeat(15) { waveform.addView(View(app).apply { background = bg(cyan, radius = 3) },
            LinearLayout.LayoutParams(dp(3), dp(3)).apply { marginEnd = dp(3) }) }
        words.addView(waveform, LinearLayout.LayoutParams(-1, dp(36)).apply { topMargin = dp(4) })
        portrait = ImageView(app).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; contentDescription = app.getString(dev.omalauncher.R.string.assistant_title)
            setOnClickListener { if (generation == null && recognizer == null && parakeet == null && pose !in setOf(CharacterPose.Speak, CharacterPose.Think)) state(CharacterPose.Play, tr("РАДА ТЕБЕ", "GLAD TO SEE YOU")) }
        }
        hero.addView(portrait, LinearLayout.LayoutParams(-1, dp(280)))
        missingArt = action(tr("Импортировать персонажа", "Import character pack")) { openSettings() }.apply { visibility = View.GONE }
        hero.addView(missingArt)
        hero.addView(words, LinearLayout.LayoutParams(-1, -2))
        content.addView(hero)
        val entry = row()
        input = EditText(app).apply {
            hint = tr("Чем помочь?", "How can I help?"); setHintTextColor(muted); setTextColor(white)
            textSize = 14f; typeface = android.graphics.Typeface.MONOSPACE; maxLines = 3; minHeight = dp(48); setPadding(dp(12), dp(8), dp(8), dp(8))
            background = bg(Color.rgb(13, 28, 42), Color.rgb(42, 94, 107))
            setOnFocusChangeListener { _, focused -> if (focused && conversationActive) stopWork() }
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, id, _ ->
                if (id == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { submit(text.toString()); true } else false
            }
        }
        entry.addWeighted(input)
        mic = action("🎙", compact = true) {
            if (conversationActive || recognizer != null || parakeet != null || generation != null || pose == CharacterPose.Speak || pose == CharacterPose.Think) stopWork()
            else { conversationActive = true; sheet.requestFocus(); listen() }
        }
        mic.contentDescription = tr("Микрофон или остановка", "Microphone or stop")
        entry.addView(mic, LinearLayout.LayoutParams(dp(56), -2).apply { marginStart = dp(6) })
        entry.addView(action("➤", compact = true) { submit(input.text.toString()) }.apply { contentDescription = tr("Отправить", "Send") }, LinearLayout.LayoutParams(dp(48), -2).apply { marginStart = dp(6) })
        sheet.addView(entry)
        details = col().apply { visibility = View.GONE }
        addActions(details, listOf(tr("Настройки", "Settings") to { submit("open settings") },
            tr("Фонарик +", "Torch on") to { submit("turn on flashlight") },
            tr("Фонарик −", "Torch off") to { submit("turn off flashlight") }))
        addActions(details, listOf("Linux" to { submit("open linux") },
            tr("Терминал", "Terminal") to { submit("open terminal") },
            tr("Файлы", "Files") to { submit("open files") }))
        metrics = label("", 14f).apply { setPadding(dp(12), dp(12), dp(12), dp(12)); background = bg(Color.rgb(20, 42, 54), Color.rgb(41, 92, 102)) }
        details.addView(metrics, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        details.addView(label(tr("Медиаплеер · системные команды", "Media · system commands"), 14f, cyan))
        addActions(details, listOf("⏮" to { submit("previous track") }, "▶" to { submit("play music") }, "Ⅱ" to { submit("pause music") }, "⏭" to { submit("next track") }))
        details.addView(label(tr("Погода · источник не подключён", "Weather · provider not connected"), 14f, muted).apply { setPadding(0, dp(12), 0, dp(8)) })
        addActions(details, listOf(tr("Проверить голос", "Test voice") to { if (generation == null) { stopRecognition(); responseEmotion = CharacterPose.Idle; speak(app.getString(if (ru) dev.omalauncher.R.string.assistant_preview_ru else dev.omalauncher.R.string.assistant_preview_en)) } }, tr("Настроить голос", "Voice settings") to { openSettings() }))
        addActions(details, listOf(tr("Полный ассистент", "Full assistant") to { openSettings(false) },
            tr("Озвучка", "Voice") to { spoken = !spoken; prefs.edit().putBoolean("spoken", spoken).apply(); if (!spoken) { stopVoice(); if (pose == CharacterPose.Speak || pose == CharacterPose.Think && generation == null) state(CharacterPose.Idle, tr("ГОТОВА", "READY")) }; reply.text = tr("Озвучка: ", "Voice: ") + spoken }))
        content.addView(details)
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (visible && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) updateSize()
        }
        return root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        visible = true; expanded = false; spoken = prefs.getBoolean("spoken", false)
        conversationActive = false
        window?.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            setLayout(-1, -1)
        }
        if (::root.isInitialized) {
            prefs.edit().putLong(SENKO_LAST_SESSION, System.currentTimeMillis()).apply()
            input.setText(""); sheet.requestFocus()
            lastGreeting = ""; refreshGreeting(); reply.text = if (prefs.getBoolean("senko_initiative", true)) senkoHint(app, ru) else tr("Рада снова быть рядом. Чем помочь?", "Glad to see you. How can I help?")
            updateSize(); state(CharacterPose.Idle, tr("РЕЖИМ ", "MODE ") + senkoMode(prefs).name)
            if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                conversationActive = true
                handler.postDelayed(resumeConversation, 350)
            }
        }
        handler.removeCallbacks(tick); handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!visible || !::root.isInitialized) return
            refreshGreeting()
            if (expanded) refreshMetrics()
            handler.postDelayed(this, 2000)
        }
    }

    private fun refreshGreeting() {
        val next = senkoGreeting(Calendar.getInstance().get(Calendar.HOUR_OF_DAY), prefs.getString("user_name", "").orEmpty(), ru)
        if (next != lastGreeting) { title.text = next; lastGreeting = next }
    }
    private fun toggle() { expanded = !expanded; updateSize() }
    private fun updateSize() {
        details.visibility = if (expanded) View.VISIBLE else View.GONE
        expand.text = if (expanded) tr("⌄  Свернуть", "⌄  Collapse") else tr("⌃  Развернуть", "⌃  Expand")
        val height = if (root.height > 0) root.height else app.resources.displayMetrics.heightPixels
        val width = if (root.width > 0) root.width else app.resources.displayMetrics.widthPixels
        val target = (height * if (expanded) .95f else .79f).toInt()
        portrait.layoutParams = LinearLayout.LayoutParams(-1, (target * .54f).toInt().coerceIn(dp(100), dp(440)))
        sheet.layoutParams = FrameLayout.LayoutParams(minOf(width, dp(560)), target, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        val sc = sheet.getChildAt(1)
        sc.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        if (expanded) refreshMetrics()
    }
    private fun refreshMetrics() {
        val info = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        val disk = StatFs(app.filesDir.path)
        val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val ram = if (info.totalMem > 0) (100 * (info.totalMem - info.availMem) / info.totalMem).toString() + "%" else "—"
        val storage = Formatter.formatFileSize(app, disk.availableBytes)
        val charge = if (level >= 0 && scale > 0) (100 * level / scale).toString() + "%" else "—"
        metrics.text = tr("Нагрузка системы", "System load") + "\nRAM " + ram + "  ·  " +
            tr("Свободно", "Free") + " " + storage + "\n" + tr("АКБ", "Battery") + " " + charge +
            (if (temp != Int.MIN_VALUE) "  ·  " + (temp / 10f) + " °C" else "")
    }
    private fun wave(rms: Float = 0f) {
        val level = rms.takeIf(Float::isFinite)?.coerceIn(0f, 12f) ?: 0f
        SenkoPresence.publishLevel(this, level / 12f)
        for (i in 0 until waveform.childCount) {
            val bar = waveform.getChildAt(i)
            val h = if (level <= 0f) 3 else (3 + level * (1f + (7 - kotlin.math.abs(7 - i)) / 5f)).toInt()
            val target = dp(h.coerceAtMost(34))
            val params = bar.layoutParams as LinearLayout.LayoutParams
            if (params.height != target) bar.layoutParams = params.apply { height = target }
        }
    }
    private fun state(next: CharacterPose, text: String) {
        if (!visible || !::status.isInitialized) return
        handler.removeCallbacks(resetPose)
        pose = next; SenkoPresence.publish(this, next); status.text = "● SENKO-SAN · " + text
        if (next in setOf(CharacterPose.Play, CharacterPose.Jump, CharacterPose.Laugh, CharacterPose.Sit, CharacterPose.Cry)) handler.postDelayed(resetPose, 1800)
        mic.text = if (conversationActive || next in listOf(CharacterPose.Listen, CharacterPose.Think, CharacterPose.Speak)) "[■]" else "[🎙]"
        if (next != CharacterPose.Listen) wave()
        missingArt.visibility = View.GONE
        if (!prefs.getBoolean("character_visible", true)) {
            artJob?.cancel(); artJob = null; portrait.setImageDrawable(null); portrait.visibility = View.GONE; return
        }
        portrait.visibility = View.VISIBLE
        if (artJob?.isActive == true) return
        artJob = scope.launch {
            val layered = playNativeLayeredCharacter(app, next, { !runtime.aura.appearance.reducedMotion }, { SenkoPresence.mouth.value }, preferLayered = true,
                currentPose = { pose }) { drawable ->
                if (visible) portrait.setImageDrawable(drawable)
            }
            if (layered || !visible) return@launch
            portrait.setImageDrawable(null)
            portrait.visibility = View.GONE
            missingArt.visibility = View.VISIBLE
        }
    }
    private fun stopVoice() {
        voiceTicket++; voiceJob?.cancel(); voiceJob = null
        androidMouthJob?.cancel(); androidMouthJob = null
        SenkoPresence.publishMouth(this, null)
        if (localVoiceOwned) runtime.speaker.stopLocal(this)
        localVoiceOwned = false
        tts?.stop()
    }
    private fun stopRecognition() {
        recognitionJob?.cancel(); recognitionJob = null
        val old = recognizer; recognizer = null; old?.cancel(); old?.destroy()
        val speech = parakeet; parakeet = null; speech?.cancel()
    }
    private fun stopWork() {
        conversationActive = false
        handler.removeCallbacks(resumeConversation)
        generation?.cancel(); generation = null; stopRecognition(); stopVoice()
        if (visible) state(CharacterPose.Idle, tr("ГОТОВА", "READY"))
    }
    private fun openSettings(configure: Boolean = true) {
        stopWork()
        val intent = Intent(app, AssistantActivity::class.java).putExtra(AssistantActivity.SESSION_SETTINGS, configure)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(intent) }.onSuccess { hide() }.onFailure { reply.text = tr("Не удалось открыть настройки", "Could not open settings") }
    }
    private fun listen() {
        if (!visible || generation != null || recognizer != null || parakeet != null) return
        stopVoice()
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            conversationActive = false
            reply.text = tr("Разреши микрофон в настройках Senko-san (⚙).", "Grant microphone access in Senko-san settings (⚙).")
            return
        }
        val locale = Locale.forLanguageTag(language)
        if (ParakeetModel.used(app, locale)) {
            val speech = Speech(app.applicationContext) { locale }
            parakeet = speech
            speech.start(hold = false, quietStop = 1800, waitStop = 10_000) { text ->
                handler.post {
                    if (parakeet === speech && visible) {
                        parakeet = null
                        recognitionJob?.cancel(); recognitionJob = null
                        if (text.isBlank()) failure(tr("Не удалось распознать речь", "No speech recognized")) else submit(text, fromVoice = true)
                    }
                }
            }
            if (speech.error != null) { stopRecognition(); failure(tr("Ошибка микрофона", "Microphone error")) }
            else {
                state(CharacterPose.Listen, tr("СЛУШАЮ", "LISTENING"))
                recognitionJob = scope.launch {
                    val started = android.os.SystemClock.elapsedRealtime()
                    while (parakeet === speech && visible) {
                        if (speech.error != null) { stopRecognition(); failure(tr("Ошибка микрофона", "Microphone error")); break }
                        if (android.os.SystemClock.elapsedRealtime() - started >= 25_000L) {
                            stopRecognition(); failure(tr("Время распознавания истекло", "Recognition timed out")); break
                        }
                        wave(speech.level * 12f)
                        delay(75)
                    }
                }
            }
            return
        }
        if (android.os.Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(app)) {
            failure(tr("Офлайн-распознавание не установлено. Открой настройки голоса.", "Offline recognition unavailable. Open voice settings.")); return
        }
        try {
            val engine = SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
            recognizer = engine
            engine.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { if (recognizer === engine) state(CharacterPose.Listen, tr("СЛУШАЮ", "LISTENING")) }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) { if (recognizer === engine && visible) wave(rmsdB) }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { if (recognizer === engine) state(CharacterPose.Think, tr("РАСПОЗНАЮ", "RECOGNIZING")) }
                override fun onError(error: Int) { if (recognizer === engine) { stopRecognition(); failure(tr("Ошибка распознавания: ", "Recognition error: ") + error) } }
                override fun onResults(results: Bundle?) {
                    if (recognizer !== engine) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    stopRecognition()
                    if (text.isNullOrBlank()) failure(tr("Не расслышала", "No speech recognized")) else submit(text, fromVoice = true)
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
            state(CharacterPose.Think, tr("ПОДКЛЮЧАЮ МИКРОФОН", "STARTING MICROPHONE"))
            recognitionJob = scope.launch {
                delay(25_000)
                if (visible && recognizer === engine) { stopRecognition(); failure(tr("Время распознавания истекло", "Recognition timed out")) }
            }
        } catch (_: Exception) { stopRecognition(); failure(tr("Микрофон недоступен", "Microphone unavailable")) }
    }
    private fun failure(text: String) {
        conversationActive = false
        handler.removeCallbacks(resumeConversation)
        if (visible) { reply.text = text; state(CharacterPose.Error, tr("ОШИБКА", "ERROR")) }
    }
    private fun voiceFinished() {
        state(responseEmotion, tr("ГОТОВА", "READY"))
        if (conversationActive && visible) {
            handler.removeCallbacks(resumeConversation)
            handler.postDelayed(resumeConversation, 450)
        }
    }
    private fun submit(raw: String, fromVoice: Boolean = false) {
        val text = raw.trim().take(1800)
        if (!visible || text.isBlank()) return
        if (isAssistantDialogueStop(text)) { stopWork(); return }
        if (generation != null) return
        if (!fromVoice) { conversationActive = false; handler.removeCallbacks(resumeConversation) }
        stopRecognition(); stopVoice()
        input.setText("")
        input.windowToken?.let { app.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it, 0) }
        state(CharacterPose.Think, tr("ДУМАЮ", "THINKING"))
        generation = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val command = if (senkoExplicitRoute(text) == null) fastAssistantCommand(text) else null
                val result: String
                if (looksLikeSecret(text)) { failure(tr("Не отправляю секреты в модель", "Secrets are not sent to the model")); return@launch }
                val profileCommand = senkoProfileCommand(text)
                val developerTool = developerToolRequest(text)
                if (developerTool != null) {
                    val context = object : ContextWrapper(app) {
                        override fun startActivity(intent: Intent) { app.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    CrakaActivity.open(context, developerTool.route)
                    hide()
                    return@launch
                } else if (profileCommand != null) {
                    result = senkoApplyProfile(prefs, conversation, profileCommand, ru)
                    refreshGreeting()
                } else if (command != null) {
                    if (command == AssistantCommand.Page.Terminal && !runtime.linuxRunning) { failure(tr("Сначала запусти Linux", "Start Linux first")); return@launch }
                    val context = object : ContextWrapper(app) {
                        override fun startActivity(intent: Intent) {
                            app.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                    val action = executeAssistantAction(context, runtime, command)
                    if (!action.completed) { failure(action.message); return@launch }
                    result = action.message
                    SenkoHabits.observe(prefs, command)
                } else {
                    val settings = readModelSettings(app)
                    if (!settings.onPhone) { failure(tr("Выбери модель на телефоне в CRAKA AI. Сеть не используется.", "Select an on-device model in CRAKA AI. Network not used.")); return@launch }
                    result = withTimeout(coreAssistantDeadline(senkoRoute(senkoMode(prefs), text).wantsCloud)) {
                        senkoComplete(runtime, app, settings, text, assistantPersona("Senko-san", ru), maxTokens = 512, conversation = conversation).display(ru)
                    }
                }
                if (!visible) return@launch
                reply.text = result
                responseEmotion = senkoEmotion(text)
                if (spoken) speak(result) else if (fromVoice) voiceFinished() else state(senkoEmotion(text), tr("ГОТОВА", "READY"))
            } catch (_: TimeoutCancellationException) { failure(tr("Модель не ответила вовремя", "Model timed out")) }
            catch (e: CancellationException) { throw e }
            catch (e: CoreLocalFailure) { failure(e.message.orEmpty().take(240)) }
            catch (_: Exception) { failure(tr("Действие или локальная модель недоступны. Проверь CRAKA AI.", "Action or local model unavailable. Check CRAKA AI.")) }
            finally { if (generation === coroutineContext[Job]) generation = null }
        }
        generation?.start()
    }
    private fun speak(text: String) {
        stopVoice()
        val ticket = voiceTicket
        val profile = senkoVoiceProfile(prefs)
        val chosenLanguage = if (prefs.getBoolean("voice_auto_language", true)) assistantVoiceLanguage(text, language) else language
        val soft = senkoSoftTone(prefs, profile, chosenLanguage)
        val rate = senkoVoiceRate(profile, soft)
        val spokenText = text.take(2500)
        state(CharacterPose.Think, tr("ГОТОВЛЮ ГОЛОС", "PREPARING VOICE"))
        val budget = senkoVoiceBudget(coreDevice(app))
        if (senkoNeuralOnly(profile)) {
            senkoLocalVoiceIssue(app, chosenLanguage, budget, runtime.speaker.speaking)?.let {
                voiceUnavailable(it)
                return
            }
        }
        if (budget && !runtime.speaker.speaking &&
            runtime.speaker.speakLocally(spokenText, chosenLanguage, senkoVoiceId(prefs, profile, chosenLanguage), rate, trackMouth = true, owner = this)) {
            localVoiceOwned = true
            voiceJob = scope.launch {
                var played = false
                val completed = withTimeoutOrNull(120_000L) {
                    while (visible && ticket == voiceTicket && runtime.speaker.ownsLocal(this@SenkoVoiceSession)) {
                        if (runtime.speaker.localPlayback) {
                            if (!played) state(CharacterPose.Speak, tr("ГОВОРЮ · SUPERTONIC", "SPEAKING · SUPERTONIC"))
                            played = true
                            SenkoPresence.publishMouth(this@SenkoVoiceSession, runtime.speaker.localMouth)
                            wave(if (runtime.speaker.localMouth == MouthShape.Rest) 2f else 6f)
                        }
                        delay(75)
                    }
                    true
                } == true
                if (!visible || ticket != voiceTicket) return@launch
                localVoiceOwned = false
                if (!completed) runtime.speaker.stopLocal(this@SenkoVoiceSession)
                if (!completed || runtime.speaker.localProblem(this@SenkoVoiceSession) != null || !played) {
                    if (senkoNeuralOnly(profile)) voiceUnavailable(dev.omalauncher.R.string.senko_neural_failed)
                    else if (!played) speakAndroid(spokenText, chosenLanguage, profile, soft, ticket)
                    else failure(tr("Голос прерван", "Voice interrupted"))
                } else voiceFinished()
            }
            return
        }
        if (senkoNeuralOnly(profile)) voiceUnavailable(dev.omalauncher.R.string.senko_neural_failed)
        else speakAndroid(spokenText, chosenLanguage, profile, soft, ticket)
    }
    private fun voiceUnavailable(reason: Int) {
        conversationActive = false
        handler.removeCallbacks(resumeConversation)
        if (visible) state(CharacterPose.Error, app.getString(reason))
    }
    private fun speakAndroid(text: String, chosenLanguage: String, profile: AssistantVoiceProfile, soft: Boolean, ticket: Long) {
        tts?.shutdown(); tts = null
        state(CharacterPose.Think, tr("ГОТОВЛЮ ГОЛОС", "PREPARING VOICE"))
        tts = TextToSpeech(app.applicationContext) { code ->
            handler.post {
                if (!visible || ticket != voiceTicket) return@post
                val engine = tts
                val voice = runCatching { engine?.voices.orEmpty().filter { !it.isNetworkConnectionRequired &&
                    it.locale.language == Locale.forLanguageTag(chosenLanguage).language &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
                    .sortedWith(compareByDescending<android.speech.tts.Voice> { it.quality }.thenBy { it.name })
                    .let { choices -> choices.firstOrNull { it.name == prefs.getString("voice_$chosenLanguage", null) } ?: choices.firstOrNull() }
                }.getOrNull()
                if (code != TextToSpeech.SUCCESS || engine == null || voice == null ||
                    engine.setVoice(voice) != TextToSpeech.SUCCESS) {
                    failure(tr("Нет установленного офлайн-голоса. Открой настройки голоса.", "No installed offline voice. Open voice settings.")); return@post
                }
                engine.setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                engine.setPitch(senkoVoicePitch(profile, soft)); engine.setSpeechRate(senkoVoiceRate(profile, soft))
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    private fun update(p: CharacterPose, s: String) { handler.post { if (visible && ticket == voiceTicket) {
                        if (p != CharacterPose.Speak) { androidMouthJob?.cancel(); androidMouthJob = null }
                        state(p, s)
                    } } }
                    override fun onStart(id: String?) = update(CharacterPose.Speak, tr("ГОВОРЮ · ANDROID", "SPEAKING · ANDROID"))
                    override fun onRangeStart(id: String?, start: Int, end: Int, frame: Int) {
                        handler.post {
                            if (visible && ticket == voiceTicket && start in 0 until text.length && end in (start + 1)..text.length) {
                                wave(5f)
                                androidMouthJob?.cancel()
                                val shapes = speechShapes(text.substring(start, end), chosenLanguage)
                                val duration = (shapes.sumOf { it.weight } * 32 / senkoVoiceRate(profile, soft)).toInt().coerceIn(45, 1200)
                                androidMouthJob = scope.launch {
                                    val began = android.os.SystemClock.uptimeMillis()
                                    for ((at, shape) in mouthCues(shapes, duration)) {
                                        delay((began + at - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0))
                                        if (visible && ticket == voiceTicket) SenkoPresence.publishMouth(this@SenkoVoiceSession, shape)
                                    }
                                    delay((began + duration - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0))
                                    SenkoPresence.publishMouth(this@SenkoVoiceSession, MouthShape.Rest)
                                }
                            }
                        }
                    }
                    override fun onDone(id: String?) { handler.post {
                        if (visible && ticket == voiceTicket) { androidMouthJob?.cancel(); androidMouthJob = null; voiceFinished() }
                    } }
                    @Deprecated("Android callback") override fun onError(id: String?) { handler.post {
                        if (visible && ticket == voiceTicket) failure(tr("Ошибка голоса", "Voice error"))
                    } }
                    override fun onStop(id: String?, interrupted: Boolean) = update(CharacterPose.Idle, tr("ГОТОВА", "READY"))
                })
                if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, ticket.toString()) != TextToSpeech.SUCCESS)
                    failure(tr("Не удалось озвучить ответ", "Could not read the answer"))
            }
        }
        handler.postDelayed({
            if (visible && ticket == voiceTicket && pose == CharacterPose.Think) {
                stopVoice(); failure(tr("Голос не запустился. Проверь настройки TTS.", "Voice did not start. Check TTS settings."))
            }
        }, 12_000)
    }
    override fun onBackPressed() { hide() }
    override fun onHide() {
        visible = false; conversation.clear(); portraitMotion?.cancel(); portraitMotion = null; SenkoPresence.clear(this); handler.removeCallbacks(resetPose); handler.removeCallbacks(tick); stopWork(); artJob?.cancel()
        tts?.shutdown(); tts = null
        if (::portrait.isInitialized) { (portrait.drawable as? Animatable)?.stop(); portrait.setImageDrawable(null) }
        super.onHide()
    }
    override fun onDestroy() {
        visible = false; portraitMotion?.cancel(); portraitMotion = null; SenkoPresence.clear(this); handler.removeCallbacksAndMessages(null); stopWork(); artJob?.cancel(); scope.cancel()
        tts?.shutdown(); tts = null
        conversation.clear()
        if (::portrait.isInitialized) { (portrait.drawable as? Animatable)?.stop(); portrait.setImageDrawable(null) }
        super.onDestroy()
    }
}
