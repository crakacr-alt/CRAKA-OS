package dev.omalauncher.craka

import android.Manifest
import android.app.PendingIntent
import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.TileService
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.App
import dev.omalauncher.R
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class AssistantActivity : ComponentActivity() {
    private val runtime get() = (application as App).runtime
    private var recognizer by mutableStateOf<SpeechRecognizer?>(null)
    private var speech: TextToSpeech? = null
    private var speechReady by mutableStateOf(false)
    private var speechStarting = false
    private var voiceIssue by mutableStateOf(false)
    private var listening by mutableStateOf(false)
    private var recognitionError by mutableStateOf(false)
    private var speaking by mutableStateOf(false)
    private var speechId = 0L
    private val offlineRecognition get() = Build.VERSION.SDK_INT >= 31 &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
    private val roles get() = getSystemService(RoleManager::class.java)
    private val preferences by lazy { getSharedPreferences("craka-assistant", MODE_PRIVATE) }
    private var assigned by mutableStateOf(false)
    private var microphoneGranted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Assistant() }
    }

    override fun onResume() {
        super.onResume()
        assigned = roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        microphoneGranted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    override fun onPause() {
        stopListening()
        stopSpeech()
        super.onPause()
    }

    override fun onDestroy() {
        speech?.shutdown()
        super.onDestroy()
    }

    private fun stopListening() {
        val previous = recognizer
        recognizer = null
        previous?.destroy()
        listening = false
    }

    private fun listen(language: String, received: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 31 || !offlineRecognition) return
        recognitionError = false
        stopSpeech()
        try {
            val engine = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            recognizer = engine
            engine.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { if (recognizer === engine) listening = false }
                override fun onError(error: Int) {
                    if (recognizer !== engine) return
                    recognitionError = true
                    stopListening()
                }
                override fun onResults(results: Bundle?) {
                    if (recognizer !== engine) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    stopListening()
                    if (text.isNullOrBlank()) recognitionError = true else received(text)
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            listening = true
            engine.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
        } catch (_: Exception) {
            stopListening()
            recognitionError = true
        }
    }

    private fun prepareSpeech(afterInit: () -> Unit = {}) {
        if (speechReady) {
            afterInit()
            return
        }
        if (speechStarting) return
        speechStarting = true
        speech?.shutdown()
        speech = TextToSpeech(applicationContext) { status ->
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                speechStarting = false
                speechReady = status == TextToSpeech.SUCCESS
                voiceIssue = !speechReady
                if (speechReady) speech?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                    private fun update(id: String?, active: Boolean) = runOnUiThread {
                        if (id == speechId.toString()) speaking = active
                    }
                    override fun onStart(utteranceId: String?) = update(utteranceId, true)
                    override fun onDone(utteranceId: String?) = update(utteranceId, false)
                    @Deprecated("Deprecated in Android")
                    override fun onError(utteranceId: String?) = update(utteranceId, false)
                    override fun onStop(utteranceId: String?, interrupted: Boolean) = update(utteranceId, false)
                })
                if (speechReady && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) afterInit()
            }
        }
    }

    private fun availableVoices(language: String) = if (!speechReady) emptyList() else {
        val locale = Locale.forLanguageTag(language)
        speech?.voices.orEmpty().filter {
            !it.isNetworkConnectionRequired && it.locale.language == locale.language &&
                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }.sortedWith(compareByDescending<android.speech.tts.Voice> { it.quality }.thenBy { it.name })
    }

    private fun stopSpeech() {
        speechId++
        speaking = false
        speech?.stop()
    }

    private fun speak(text: String, language: String) = prepareSpeech {
        val engine = speech ?: return@prepareSpeech
        val voices = availableVoices(language)
        val selected = preferences.getString("voice_$language", null)
        val voice = voices.firstOrNull { it.name == selected } ?: voices.firstOrNull()
        if (voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS) {
            voiceIssue = true
            return@prepareSpeech
        }
        val tone = preferences.getString("tone_$language", "clear")
        engine.setPitch(if (tone == "soft") 1.22f else 1.0f)
        engine.setSpeechRate(if (tone == "soft") .86f else .96f)
        voiceIssue = engine.speak(text.take(2500), TextToSpeech.QUEUE_FLUSH, null, (++speechId).toString()) != TextToSpeech.SUCCESS
    }

    @Composable
    private fun Assistant() {
        val scope = rememberCoroutineScope()
        var generation by remember { mutableStateOf<Job?>(null) }
        var characterRevision by remember { mutableIntStateOf(0) }
        var posePreview by remember { mutableStateOf<CharacterPose?>(null) }
        var reaction by remember { mutableStateOf<CharacterPose?>(null) }
        var reactionTick by remember { mutableIntStateOf(0) }
        var characterOffset by remember { mutableStateOf(Offset.Zero) }
        var dragging by remember { mutableStateOf(false) }
        val maxDrag = with(LocalDensity.current) { 48.dp.toPx() }
        fun react(pose: CharacterPose) {
            posePreview = null
            reaction = pose
            reactionTick++
        }
        LaunchedEffect(reactionTick) {
            delay(1600)
            reaction = null
        }
        var prompt by rememberSaveable { mutableStateOf("") }
        var answer by rememberSaveable { mutableStateOf("") }
        var workspace by rememberSaveable { mutableStateOf(false) }
        var configure by rememberSaveable { mutableStateOf(false) }
        var assistantName by rememberSaveable { mutableStateOf(preferences.getString("name", "").orEmpty()) }
        var russian by rememberSaveable { mutableStateOf(preferences.getBoolean("russian", Locale.getDefault().language == "ru")) }
        var spoken by rememberSaveable { mutableStateOf(preferences.getBoolean("spoken", false)) }
        val language = if (russian) "ru-RU" else "en-US"
        var voiceName by remember(language) { mutableStateOf(preferences.getString("voice_$language", null)) }
        var softTone by remember(language) { mutableStateOf(preferences.getString("tone_$language", "clear") == "soft") }
        val voices = remember(configure, language, speechReady) { if (configure) availableVoices(language) else emptyList() }
        LaunchedEffect(configure) { if (configure) prepareSpeech() }
        val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            assigned = roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)
        }
        val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            microphoneGranted = it
            if (it) listen(language) { text -> prompt = text }
        }
        val appearance = runtime.aura.appearance
        val wallpaper = if (appearance.enabled) auraWallpaper(runtime) else null

        fun openCore(project: Boolean) {
            val text = prompt.trim()
            if (project && text.isEmpty()) return
            CrakaActivity.open(this, CrakaActivity.AI, text.takeIf { it.isNotEmpty() }, reviewTask = project)
        }

        fun submit() {
            val text = prompt.trim()
            if (text.isEmpty() || generation != null) return
            stopListening()
            stopSpeech()
            val command = fastAssistantCommand(text)
            if (command == null && assistantWorkspaceRequest(text)) {
                runtime.start()
                workspace = true
                return
            }
            if (command == null) {
                generation = scope.launch {
                    try {
                        val settings = readModelSettings(this@AssistantActivity)
                        answer = CoreInference.complete(runtime, this@AssistantActivity, settings, listOf(Message("user", text)))
                        if (spoken) speak(answer, language)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        answer = getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(180))
                    } finally {
                        generation = null
                    }
                }
            } else {
                answer = executeAssistantCommand(this, runtime, command)
                if (spoken) speak(answer, language)
            }
        }

        if (workspace) ShellWorkspace(runtime, prompt, review = true) { workspace = false }
        Column(
            Modifier.fillMaxSize().background(Backdrop).safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Action(stringResource(R.string.craka_close)) { finish() }
                Action(stringResource(R.string.craka_settings), highlight = configure) { configure = !configure }
            }
            val pose = when {
                configure && posePreview != null -> checkNotNull(posePreview)
                listening -> CharacterPose.Listen
                recognizer != null || generation != null -> CharacterPose.Think
                speaking -> CharacterPose.Speak
                recognitionError -> CharacterPose.Error
                dragging -> CharacterPose.Walk
                else -> reaction ?: CharacterPose.Idle
            }
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.offset { IntOffset(characterOffset.x.roundToInt(), characterOffset.y.roundToInt()) }
                        .size(126.dp).clip(CircleShape).background(ConsoleSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    if (appearance.enabled) AuraSurface(appearance, wallpaper, Modifier.matchParentSize(), tint = if (listening) Blue else Violet,
                        shade = if (listening) .12f else .26f, interactive = true)
                    CrakaText(stringResource(R.string.assistant_orb), color = if (listening || reaction != null || dragging) Mint else Ink, size = 49)
                    CharacterArt(pose, characterRevision, !appearance.reducedMotion, Modifier.matchParentSize())
                    Box(
                        Modifier.matchParentSize().pointerInput(maxDrag) {
                            var travelled = 0f
                            var start = Offset.Zero
                            detectDragGestures(
                                onDragStart = { start = characterOffset; travelled = 0f; dragging = true },
                                onDragCancel = { dragging = false },
                                onDragEnd = {
                                    dragging = false
                                    val displacement = (characterOffset - start).getDistance()
                                    react(if (travelled > displacement * 1.65f && travelled > maxDrag) CharacterPose.Laugh else CharacterPose.Sit)
                                },
                            ) { change, delta ->
                                change.consume()
                                travelled += delta.getDistance()
                                val next = characterOffset + delta
                                characterOffset = Offset(next.x.coerceIn(-maxDrag, maxDrag), next.y.coerceIn(-maxDrag / 2, maxDrag / 2))
                            }
                        }.pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { react(CharacterPose.Play) },
                                onDoubleTap = { react(CharacterPose.Jump) },
                                onLongPress = { react(CharacterPose.Laugh) },
                            )
                        },
                    )
                }
            }
            CrakaText(assistantName.ifBlank { stringResource(R.string.assistant_title) }, bold = true, size = 24)
            CrakaText(stringResource(when {
                listening -> R.string.assistant_listening
                speaking -> R.string.assistant_speaking
                generation != null -> R.string.craka_wait
                recognizer != null -> R.string.assistant_processing
                recognitionError -> R.string.assistant_recognition_error
                !offlineRecognition -> R.string.assistant_offline_unavailable
                else -> R.string.assistant_idle
            }), color = if (recognitionError) Pink else Muted, size = 13)
            Field(prompt, { prompt = it.take(MAX_AGENT_TASK) }, stringResource(R.string.assistant_prompt), Modifier.fillMaxWidth(), onSubmit = ::submit)
            if (answer.isNotBlank()) SurfaceCard(Modifier.fillMaxWidth()) { CrakaText(answer, color = Mint) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action(stringResource(if (recognizer != null) R.string.assistant_stop else R.string.assistant_dictate), Modifier.weight(1f), enabled = offlineRecognition) {
                    if (recognizer != null) stopListening()
                    else if (microphoneGranted) listen(language) { prompt = it }
                    else microphone.launch(Manifest.permission.RECORD_AUDIO)
                }
                if (generation != null) {
                    Action(stringResource(R.string.assistant_cancel_generation), Modifier.weight(1f)) { generation?.cancel() }
                } else {
                    Action(stringResource(R.string.craka_send), Modifier.weight(1f), highlight = true, enabled = prompt.isNotBlank(), onClick = ::submit)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action(stringResource(R.string.craka_ai), Modifier.weight(1f)) { openCore(false) }
                Action(stringResource(R.string.craka_opencode), Modifier.weight(1f), enabled = prompt.isNotBlank()) { openCore(true) }
            }
            if (configure) {
                CharacterSettings(characterRevision, { characterRevision++ }, { posePreview = it })
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Field(assistantName, {
                        assistantName = it.filterNot(Char::isISOControl).take(40)
                        preferences.edit().putString("name", assistantName).apply()
                    }, stringResource(R.string.assistant_name), Modifier.fillMaxWidth())
                    Action(stringResource(if (russian) R.string.assistant_language_ru else R.string.assistant_language_en)) {
                        stopListening()
                        stopSpeech()
                        russian = !russian
                        preferences.edit().putBoolean("russian", russian).apply()
                    }
                    Action(stringResource(if (spoken) R.string.assistant_speech_on else R.string.assistant_speech_off), highlight = spoken) {
                        spoken = !spoken
                        if (!spoken) stopSpeech()
                        preferences.edit().putBoolean("spoken", spoken).apply()
                    }
                    Action(stringResource(if (softTone) R.string.assistant_voice_soft else R.string.assistant_voice_clear)) {
                        softTone = !softTone
                        preferences.edit().putString("tone_$language", if (softTone) "soft" else "clear").apply()
                    }
                    if (voices.isNotEmpty()) {
                        Action(voiceName?.takeIf { name -> voices.any { it.name == name } }
                            ?: stringResource(R.string.assistant_voice_auto)) {
                            val next = voices.getOrNull(voices.indexOfFirst { it.name == voiceName } + 1)
                            voiceName = next?.name
                            preferences.edit().putString("voice_$language", voiceName).apply()
                        }
                        Action(stringResource(R.string.assistant_voice_preview)) {
                            speak(getString(if (russian) R.string.assistant_preview_ru else R.string.assistant_preview_en), language)
                        }
                        Action(stringResource(R.string.assistant_voice_mute)) { stopSpeech() }
                    }
                    if (voiceIssue || speechReady && voices.isEmpty()) {
                        CrakaText(stringResource(R.string.assistant_tts_unavailable), color = Muted)
                    }
                    Action(stringResource(if (assigned) R.string.assistant_assigned else R.string.assistant_assign), enabled = roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                        role.launch(roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                    }
                    Action(stringResource(R.string.assistant_app_permissions)) {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null)))
                    }
                    if (Build.VERSION.SDK_INT >= 33) Action(stringResource(R.string.assistant_add_tile)) {
                        getSystemService(StatusBarManager::class.java).requestAddTileService(
                            ComponentName(this@AssistantActivity, AssistantTile::class.java), getString(R.string.assistant_title),
                            Icon.createWithResource(this@AssistantActivity, R.drawable.ic_craka_tile), mainExecutor,
                        ) {}
                    }
                }
            } else if (!assigned && roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                Action(stringResource(R.string.assistant_assign), Modifier.fillMaxWidth()) {
                    role.launch(roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
                }
            }
        }
    }
}

class AssistantTile : TileService() {
    override fun onClick() {
        if (isLocked) unlockAndRun(::open) else open()
    }

    private fun open() {
        val intent = Intent(this, AssistantActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
