package dev.omalauncher.craka

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CoreMemoryPanel(store: CoreStore) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("craka-core", android.content.Context.MODE_PRIVATE) }
    var rememberNotes by remember { mutableStateOf(prefs.getBoolean("use_notes", false)) }
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var edit by remember { mutableStateOf<Long?>(null) }
    var pendingDelete by remember { mutableStateOf<Long?>(null) }
    var changed by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val notes by produceState(emptyList(), changed, query) {
        value = withContext(Dispatchers.IO) { store.notes(query) }
    }

    fun io(onSuccess: () -> Unit = {}, onFinally: () -> Unit = {}, action: () -> Unit) {
        scope.launch {
            notice = null
            try {
                withContext(Dispatchers.IO) { action() }
                changed++
                onSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(180))
            } finally {
                onFinally()
            }
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) io { requireNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(store.backup()) } }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) io {
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                store.importNotes(input.readBoundedBytes(2 * 1024 * 1024 + 1))
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Action(stringResource(R.string.craka_core_use_memory), highlight = rememberNotes) {
            rememberNotes = !rememberNotes
            prefs.edit().putBoolean("use_notes", rememberNotes).apply()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Action(stringResource(R.string.craka_core_export), Modifier.weight(1f)) { export.launch("craka-ai-memory.json") }
            Action(stringResource(R.string.craka_core_import), Modifier.weight(1f)) { import.launch(arrayOf("application/json", "text/plain")) }
        }
        Field(query, { query = it.take(180) }, stringResource(R.string.craka_core_search))
        SurfaceCard(Modifier.fillMaxWidth(), color = ConsoleSurface) {
            Field(title, { title = it.take(96) }, stringResource(R.string.craka_core_note_title))
            Field(body, { body = it.take(8000) }, stringResource(R.string.craka_core_note_body), lines = 3)
            Action(stringResource(R.string.craka_save), highlight = true, enabled = !saving && title.isNotBlank() && body.isNotBlank()) {
                val name = title
                val text = body
                val id = edit
                saving = true
                io(onSuccess = {
                    if (title == name && body == text && edit == id) {
                        title = ""; body = ""; edit = null
                    }
                }, onFinally = { saving = false }) {
                    store.saveNote(name, text, id)
                }
            }
        }
        notice?.let { CrakaText(it, color = Pink, maxLines = 4) }
        notes.forEach { note ->
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(note.title, bold = true, color = Mint)
                CrakaText(note.body, maxLines = if (edit == note.id) 8 else 4)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Action(stringResource(R.string.craka_core_edit)) {
                        edit = note.id; title = note.title; body = note.body
                    }
                    Action(stringResource(R.string.craka_core_remove), highlight = pendingDelete == note.id) {
                        if (pendingDelete == note.id) {
                            pendingDelete = null
                            io { store.deleteNote(note.id) }
                        } else pendingDelete = note.id
                    }
                }
            }
        }
    }
}
