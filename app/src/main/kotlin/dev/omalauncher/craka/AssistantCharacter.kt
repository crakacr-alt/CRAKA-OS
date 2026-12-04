package dev.omalauncher.craka

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.omalauncher.R
import dev.omalauncher.upgrade.writeAtomically
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
}

private const val CharacterAssetLimit = 4 * 1024 * 1024

private fun characterFile(context: Context, pose: CharacterPose) = File(context.filesDir, "assistant-character/${pose.name}.image")

private fun readCharacter(bytes: ByteArray) = ImageDecoder.decodeDrawable(
    ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
) { decoder, info, _ ->
    require(info.mimeType in setOf("image/png", "image/jpeg", "image/gif", "image/webp"))
    val (width, height) = info.size.width to info.size.height
    require(width in 1..2048 && height in 1..2048)
    if (maxOf(width, height) > 512) decoder.setTargetSampleSize(4)
}

internal fun assistantCharacterDrawable(context: Context, pose: CharacterPose, animate: Boolean): android.graphics.drawable.Drawable? {
    val file = characterFile(context, pose).takeIf { it.isFile } ?: characterFile(context, CharacterPose.Idle)
    return runCatching {
        val bytes = file.inputStream().use { it.readBoundedBytes(CharacterAssetLimit + 1) }
        require(bytes.size <= CharacterAssetLimit)
        if (animate) readCharacter(bytes)
        else android.graphics.drawable.BitmapDrawable(context.resources, ImageDecoder.decodeBitmap(
            ImageDecoder.createSource(ByteBuffer.wrap(bytes)),
        ) { decoder, _, _ -> decoder.setTargetSampleSize(4) })
    }.getOrNull()
}

@Composable
internal fun CharacterArt(pose: CharacterPose, revision: Int, animate: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val image by produceState<android.graphics.drawable.Drawable?>(null, pose, revision, animate) {
        value = withContext(Dispatchers.IO) { assistantCharacterDrawable(context, pose, animate) }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(image, lifecycle, animate) {
        val animation = image as? AnimatedImageDrawable
        animation?.repeatCount = if (pose == CharacterPose.Idle) 0 else AnimatedImageDrawable.REPEAT_INFINITE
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
    if (image == null) BuiltInCharacter(pose, animate, modifier) else AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { it.setImageDrawable(image) }, modifier = modifier,
    )
}

@Composable
internal fun CharacterSettings(revision: Int, changed: () -> Unit, preview: (CharacterPose?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pose by remember { mutableStateOf(CharacterPose.Idle) }
    var target by remember { mutableStateOf(CharacterPose.Idle) }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val present = remember(pose, revision) { characterFile(context, pose).isFile }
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
        CrakaText(stringResource(R.string.assistant_character), size = 17, bold = true)
        Action(stringResource(R.string.assistant_character_pose, stringResource(pose.label)), enabled = !busy) {
            pose = CharacterPose.entries[(pose.ordinal + 1) % CharacterPose.entries.size]
            preview(pose)
        }
        Action(stringResource(R.string.assistant_character_import), enabled = !busy) {
            target = pose
            picker.launch(arrayOf("image/png", "image/jpeg", "image/gif", "image/webp"))
        }
        if (present) Action(stringResource(R.string.assistant_character_remove), enabled = !busy) {
            error = !characterFile(context, pose).delete()
            changed()
        }
        Action(stringResource(R.string.assistant_character_live)) { preview(null) }
        if (error) CrakaText(stringResource(R.string.assistant_character_error), color = Pink)
    }
}
