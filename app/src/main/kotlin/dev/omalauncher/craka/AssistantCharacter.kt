package dev.omalauncher.craka

import android.content.Context
import android.content.Intent
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Animatable
import android.net.Uri
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.voice.MouthShape
import dev.omalauncher.upgrade.writeAtomically
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

internal enum class CharacterPose(val label: Int) {
    Idle(R.string.assistant_pose_idle), Listen(R.string.assistant_pose_listen), Think(R.string.assistant_pose_think),
    Speak(R.string.assistant_pose_speak), Error(R.string.assistant_pose_error), Sleep(R.string.assistant_pose_sleep),
    Eat(R.string.assistant_pose_eat), Play(R.string.assistant_pose_play), Walk(R.string.assistant_pose_walk),
    Jump(R.string.assistant_pose_jump), Fall(R.string.assistant_pose_fall), Sit(R.string.assistant_pose_sit),
    Read(R.string.assistant_pose_read), Write(R.string.assistant_pose_write), Study(R.string.assistant_pose_study),
    Laugh(R.string.assistant_pose_laugh), Cry(R.string.assistant_pose_cry),
    ;

    val layeredStates get() = when (this) {
        Speak -> listOf("speak", "talk")
        Write -> listOf("work", "write", "type")
        Walk -> listOf("walk", "walk_right", "interact")
        Laugh -> listOf(packState, "emotion")
        Jump, Sit, Play -> listOf(packState, "interact")
        Eat -> listOf("eat", "tea")
        Study -> listOf("study", "read", "work")
        Fall -> listOf("fall", "error")
        else -> listOf(packState)
    }

    val packState get() = when (this) {
        Speak -> "talk"
        Walk -> "walk_right"
        Cry -> "sad"
        else -> name.lowercase()
    }
}

internal val characterRevision = MutableStateFlow(0)

internal fun characterFile(context: Context, pose: CharacterPose) = File(context.filesDir, "assistant-character/${pose.name}.image")

private fun readCharacter(bytes: ByteArray) = ImageDecoder.decodeDrawable(
    ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
) { decoder, info, _ ->
    require(info.mimeType in setOf("image/png", "image/jpeg", "image/gif", "image/webp"))
    val (width, height) = info.size.width to info.size.height
    require(width in 1..2048 && height in 1..2048)
    if (maxOf(width, height) > 512) decoder.setTargetSampleSize(4)
}

internal fun assistantCharacterDrawable(context: Context, pose: CharacterPose, animate: Boolean): android.graphics.drawable.Drawable? {
    return runCatching {
        val exact = characterFile(context, pose)
        if (!exact.isFile) {
            layeredCharacterPoster(context, pose)?.let { return android.graphics.drawable.BitmapDrawable(context.resources, it) }
        }
        val clip = if (exact.isFile) null else characterPack(context).clip(pose.packState)
        val fallback = if (exact.isFile) exact else characterFile(context, CharacterPose.Idle)
        val bytes = clip?.bytes ?: fallback.inputStream().use { it.readBoundedBytes(CharacterAssetLimit + 1) }
        require(bytes.size <= CharacterAssetLimit)
        if (animate) readCharacter(bytes).also { drawable ->
            (drawable as? AnimatedImageDrawable)?.repeatCount =
                if (clip?.loop ?: (pose != CharacterPose.Idle)) AnimatedImageDrawable.REPEAT_INFINITE else 0
        }
        else android.graphics.drawable.BitmapDrawable(context.resources, ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
        ) { decoder, _, _ -> decoder.setTargetSampleSize(4) })
    }.getOrNull() ?: senkoPreviewDrawable(context, pose)
}

private fun senkoPreviewDrawable(context: Context, pose: CharacterPose): android.graphics.drawable.Drawable? {
    val index = when (pose) {
        CharacterPose.Listen, CharacterPose.Sleep -> 1
        CharacterPose.Think, CharacterPose.Read, CharacterPose.Study, CharacterPose.Write -> 2
        CharacterPose.Speak -> 3
        CharacterPose.Laugh, CharacterPose.Play, CharacterPose.Jump -> 4
        else -> 0
    }
    if (index != 0) {
        val frame = runCatching {
            val sheet = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.senko_preview_faces)
            require(sheet.width == 320 && sheet.height == 48)
            android.graphics.Bitmap.createBitmap(sheet, index * 64, 0, 64, 48)
        }.getOrNull()
        if (frame != null) return android.graphics.drawable.BitmapDrawable(context.resources, frame)
    }
    return context.getDrawable(R.drawable.senko_preview_portrait)
}

@Composable
internal fun layeredCompanionInstalled(): Boolean {
    val context = LocalContext.current
    val revision by characterRevision.collectAsState()
    val installed by produceState(false, context, revision) {
        value = withContext(Dispatchers.IO) {
            runCatching { characterPack(context).open()?.use { zip ->
                val manifest = zip.manifest()
                if (manifest.getInt("schema_version") != 2) false
                else { parseLayeredCharacter(manifest); true }
            } ?: false }.getOrDefault(false)
        }
    }
    return installed
}

@Composable
internal fun characterArtworkAvailable(pose: CharacterPose): Boolean {
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val revision by characterRevision.collectAsState()
    val available by produceState(emptySet<CharacterPose>(), context, revision) {
        value = withContext(Dispatchers.IO) {
            if (characterPack(context).installed) CharacterPose.entries.toSet()
            else CharacterPose.entries.filter { characterFile(context, it).isFile }.toSet()
        }
    }
    return pose in available || CharacterPose.Idle in available || resources.getDrawable(R.drawable.senko_preview_portrait, null) != null
}

private data class CharacterSource(
    val hasPack: Boolean,
    val layered: LayeredCharacter?,
    val overrides: Set<CharacterPose>,
)

@Composable
internal fun CharacterArt(
    pose: CharacterPose,
    animate: Boolean,
    modifier: Modifier,
    compact: Boolean = false,
    installedOnly: Boolean = false,
    mouth: MouthShape? = null,
    layeredOnly: Boolean = false,
    exactState: String? = null,
    replay: Int = 0,
) {
    if (!companionResumed()) return
    val context = LocalContext.current
    val revision by characterRevision.collectAsState()
    val source by key(revision) {
        produceState<CharacterSource?>(null, context) {
            value = withContext(Dispatchers.IO) {
                val pack = characterPack(context)
                val layered = runCatching {
                    pack.open()?.use { zip ->
                        val manifest = zip.manifest()
                        if (manifest.getInt("schema_version") == 2) parseLayeredCharacter(manifest) else null
                    }
                }.getOrNull()
                CharacterSource(pack.installed, layered, CharacterPose.entries.filter { characterFile(context, it).isFile }.toSet())
            }
        }
    }
    val art = source ?: return
    if (installedOnly && !art.hasPack || layeredOnly && art.layered == null) return
    val quality = companionQuality(animate, compact)
    if (art.layered != null && (layeredOnly || pose !in art.overrides)) {
        key(revision, quality) { LayeredCharacterArt(art.layered, pose, mouth, quality, modifier, exactState = exactState, replay = replay) }
    } else {
        LegacyCharacterArt(pose, revision, quality != CharacterQuality.Static, modifier)
    }
}

@Composable
internal fun CompanionIndicator(runtime: Runtime, pose: CharacterPose) {
    val context = LocalContext.current
    val revision by characterRevision.collectAsState()
    val installed by produceState(false, context, revision) {
        value = withContext(Dispatchers.IO) {
            characterPack(context).installed && context.getSharedPreferences("craka-assistant", Context.MODE_PRIVATE)
                .getBoolean("character_visible", true)
        }
    }
    if (!installed) return
    val label = stringResource(R.string.assistant_title)
    CharacterArt(pose, !runtime.aura.appearance.reducedMotion,
        Modifier.size(36.dp).semantics { contentDescription = label }.clickable {
            context.startActivity(senkoConversationIntent(context))
        }, compact = true, installedOnly = true)
}

@Composable
private fun LegacyCharacterArt(pose: CharacterPose, revision: Int, animate: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val image by key(pose, revision, animate) {
        produceState<android.graphics.drawable.Drawable?>(null, context) {
            value = withContext(Dispatchers.IO) { assistantCharacterDrawable(context, pose, animate) }
        }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(image, lifecycle, animate) {
        val animation = image as? AnimatedImageDrawable
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && animate) animation?.start()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) animation?.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            animation?.stop()
        }
    }
    if (image == null) return
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { view ->
            if (view.drawable !== image) {
                (view.drawable as? Animatable)?.stop()
                view.setImageDrawable(image)
            }
            if (animate && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) (image as? Animatable)?.start()
        }, modifier = modifier,
    )
}

@Composable
internal fun CharacterSettings(visible: Boolean, toggleVisible: () -> Unit, preview: (CharacterPose?) -> Unit) {
    val revision by characterRevision.collectAsState()
    fun changed() { characterRevision.value++ }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pose by remember { mutableStateOf(CharacterPose.Idle) }
    var target by remember { mutableStateOf(CharacterPose.Idle) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val present = remember(pose, revision) { characterFile(context, pose).isFile }
    val pack = remember(context) { characterPack(context) }
    val hasPack = remember(pack, revision) { pack.installed }
    val layeredPreview by key(pack, revision) {
        produceState<LayeredCharacter?>(null) {
            value = withContext(Dispatchers.IO) {
                runCatching { pack.open()?.use { zip ->
                    val manifest = zip.manifest()
                    if (manifest.getInt("schema_version") == 2) parseLayeredCharacter(manifest) else null
                } }.getOrNull()
            }
        }
    }
    var showPackPreview by remember(revision) { mutableStateOf(false) }
    var selectedState by remember(revision) { mutableIntStateOf(0) }
    var secretTaps by remember(revision) { mutableIntStateOf(0) }
    var lastSecretTap by remember(revision) { mutableLongStateOf(0L) }
    var showSecret by remember(revision) { mutableStateOf(false) }
    val packPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            val job = currentCoroutineContext()
                            pack.install(input, ::validateCharacterFrame, job::ensureActive) { readCharacter(it) }
                        }
                    }
                    error = false
                    changed()
                    preview(CharacterPose.Idle)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = true
                } finally {
                    busy = false
                }
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && !busy) {
            val selected = target
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val input = requireNotNull(context.contentResolver.openInputStream(uri))
                        val bytes = input.use { it.readBoundedBytes(CharacterAssetLimit + 1) }
                        require(bytes.size in 1..CharacterAssetLimit)
                        readCharacter(bytes)
                        writeAtomically(characterFile(context, selected), bytes)
                    }
                    error = false
                    changed()
                    preview(selected)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    error = true
                } finally {
                    busy = false
                }
            }
        }
    }
    SurfaceCard(Modifier.fillMaxWidth()) {
        val privatePack = layeredPreview?.takeIf { it.hasPrivateEasterEgg() }
        val secretTrigger = if (privatePack != null && !busy) Modifier.clickable {
            val now = android.os.SystemClock.elapsedRealtime()
            secretTaps = if (now - lastSecretTap <= 1500L) secretTaps + 1 else 1
            lastSecretTap = now
            if (secretTaps >= 7) {
                secretTaps = 0
                showSecret = true
            }
        } else Modifier
        CrakaText(stringResource(R.string.assistant_character), modifier = secretTrigger, size = 17, bold = true)
        if (showSecret && privatePack != null && !busy && companionResumed()) {
            androidx.compose.ui.window.Dialog(onDismissRequest = { showSecret = false }) {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    LayeredCharacterArt(privatePack, CharacterPose.Idle, null, CharacterQuality.Static,
                        Modifier.fillMaxWidth().height(360.dp).clickable { showSecret = false }, exactState = PRIVATE_COMPANION_STATE)
                    Action(stringResource(R.string.craka_close)) { showSecret = false }
                }
            }
        }
        Action(stringResource(if (visible) R.string.character_pack_hide else R.string.character_pack_show), onClick = toggleVisible)
        Action(stringResource(R.string.assistant_character_pose, stringResource(pose.label)), enabled = !busy) {
            pose = CharacterPose.entries[(pose.ordinal + 1) % CharacterPose.entries.size]
            preview(pose)
        }
        Action(stringResource(R.string.assistant_character_import), enabled = !busy) {
            target = pose
            picker.launch(arrayOf("image/png", "image/jpeg", "image/gif", "image/webp"))
        }
        Action(stringResource(R.string.character_pack_import), enabled = !busy) {
            packPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        if (hasPack) Action(stringResource(R.string.character_pack_remove), enabled = !busy) {
            error = !pack.remove()
            if (!error) changed()
        }
        if (present) Action(stringResource(R.string.assistant_character_remove), enabled = !busy) {
            error = !characterFile(context, pose).delete()
            changed()
        }
        val layered = layeredPreview
        if (hasPack && layered != null) {
            Action(stringResource(if (showPackPreview) R.string.character_preview_close else R.string.character_preview_open), enabled = !busy) {
                showPackPreview = !showPackPreview
                if (showPackPreview) preview(null)
            }
            if (showPackPreview) {
                val names = layered.previewStateNames()
                val index = selectedState.coerceIn(0, names.lastIndex)
                val state = names[index]
                CrakaText(stringResource(R.string.character_preview_index, index + 1, names.size, state))
                if (companionResumed()) {
                    val quality = companionQuality(true, false)
                    key(revision, state, quality) {
                        LayeredCharacterArt(layered, CharacterPose.Idle, null, quality,
                            Modifier.fillMaxWidth().height(220.dp), exactState = state)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        Action(stringResource(R.string.character_preview_previous)) {
                            selectedState = (index - 1 + names.size) % names.size
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        Action(stringResource(R.string.character_preview_next)) {
                            selectedState = (index + 1) % names.size
                        }
                    }
                }
            }
        }
        Action(stringResource(R.string.assistant_character_live)) { preview(null) }
        if (error) CrakaText(stringResource(R.string.assistant_character_error), color = Pink)
    }
}
