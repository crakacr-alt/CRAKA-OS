package dev.omalauncher.craka

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.terminal.TerminalLibrary
import dev.omalauncher.ui.KeyboardSink
import dev.omalauncher.ui.terminal.NativeTerminalView
import dev.omalauncher.wayland.Keys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProfileScreen(store: ProfileStore, open: (String) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val profiles by store.profiles.collectAsState()
    val active by store.active.collectAsState()
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf<ServerProfile?>(null) }
    var removing by remember { mutableStateOf<ServerProfile?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action(stringResource(R.string.craka_add), highlight = true) { edit = ServerProfile() }
            Action(stringResource(R.string.craka_ssh), enabled = store.selected?.connectable == true) { open(CrakaActivity.SSH) }
            Action(stringResource(R.string.craka_sftp), enabled = store.selected?.connectable == true) { open(CrakaActivity.FILES) }
        }
        error?.let { CrakaText(it, color = Pink) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(profiles, key = { it.id }) { profile ->
                SurfaceCard(Modifier.fillMaxWidth()) {
                    CrakaText(profile.label, bold = true, color = if (profile.id == active) Mint else Ink)
                    if (profile.id == active) CrakaText(stringResource(R.string.craka_selected), size = 12, color = Mint)
                    if (profile.host.isNotBlank()) {
                        CrakaText(loginLabel(profile) + ":" + profile.port, mono = true, color = Muted)
                    } else {
                        CrakaText(stringResource(R.string.craka_edit_profile_first), size = 12, color = Muted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Action(stringResource(R.string.craka_ssh), enabled = profile.connectable) { store.select(profile.id); open(CrakaActivity.SSH) }
                        Action(stringResource(R.string.craka_sftp), enabled = profile.connectable) { store.select(profile.id); open(CrakaActivity.FILES) }
                    }
                    Action(stringResource(R.string.craka_monitor_title), Modifier.fillMaxWidth(), enabled = profile.connectable) { store.select(profile.id); open(CrakaActivity.MONITOR) }
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Action(stringResource(R.string.craka_choose), enabled = profile.id != active) { store.select(profile.id) }
                        Action(stringResource(R.string.craka_edit)) { edit = profile }
                        Action(stringResource(R.string.craka_remove)) { removing = profile }
                    }
                }
            }
        }
    }
    edit?.let { profile -> key(profile.id) { ProfileEditor(store, profile) { edit = null } } }
    removing?.let { profile ->
        ConfirmDialog(stringResource(R.string.craka_delete_profile), { removing = null }, R.string.craka_remove) {
            scope.launch {
                error = try {
                    withContext(Dispatchers.IO) { store.remove(profile) }
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    resources.getString(R.string.craka_secure_error)
                }
                removing = null
            }
        }
    }
}

@Composable
private fun ProfileEditor(store: ProfileStore, existing: ServerProfile, close: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf(existing) }
    var secret by remember { mutableStateOf<ServerSecret?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(existing.id) {
        try {
            secret = withContext(Dispatchers.IO) { store.secret(existing.id) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = resources.getString(R.string.craka_secure_error)
        }
    }
    Dialog(onDismissRequest = { if (!busy) close() }, properties = androidx.compose.ui.window.DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
        SurfaceCard(Modifier.fillMaxWidth().heightIn(max = 660.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CrakaText(stringResource(R.string.craka_profiles), size = 19, bold = true)
                LabeledField(R.string.craka_name, profile.label) { profile = profile.copy(label = it) }
                LabeledField(R.string.craka_host, profile.host) { profile = profile.copy(host = it) }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    LabeledField(R.string.craka_user, profile.user, Modifier.weight(1f)) { profile = profile.copy(user = it) }
                    LabeledField(R.string.craka_port, profile.port, Modifier.weight(.55f)) { profile = profile.copy(port = it.filter(Char::isDigit).take(5)) }
                }
                LabeledField(R.string.craka_pin, profile.fingerprint) { profile = profile.copy(fingerprint = it) }
                CrakaText(stringResource(R.string.craka_pin_help), size = 11, color = Muted)
                LabeledField(R.string.craka_path, profile.directory) { profile = profile.copy(directory = it) }
                secret?.let { current ->
                    LabeledField(R.string.craka_key_passphrase, current.passphrase, password = true) { secret = current.copy(passphrase = it) }
                    LabeledField(R.string.craka_key, current.privateKey, password = true, lines = 3) { secret = current.copy(privateKey = it) }
                }
                error?.let { CrakaText(it, color = Pink) }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Action(stringResource(R.string.craka_cancel), enabled = !busy, onClick = close)
                    Action(stringResource(R.string.craka_save), highlight = true, enabled = !busy && secret != null) {
                        val candidate = profile.copy(
                            label = profile.label.trim(), host = profile.host.trim(), user = profile.user.trim(),
                            fingerprint = profile.fingerprint.trim(), directory = profile.directory.trim().ifEmpty { "." },
                        )
                        val credentials = secret
                        if (!candidate.connectable || credentials == null) {
                            error = resources.getString(R.string.craka_invalid_profile)
                        } else {
                            busy = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { store.save(candidate, credentials) }
                                    close()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    error = resources.getString(R.string.craka_secure_error)
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LabeledField(
    resource: Int, value: String, modifier: Modifier = Modifier,
    password: Boolean = false, lines: Int = 1, update: (String) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val label = stringResource(resource)
        CrakaText(label, color = Muted, size = 12)
        Field(value, update, label, Modifier.fillMaxWidth(), lines = lines,
            transform = if (password) PasswordVisualTransformation() else VisualTransformation.None, password = password)
    }
}

@Composable
internal fun ConfirmDialog(text: String, dismiss: () -> Unit, confirmLabel: Int, confirm: () -> Unit) {
    Dialog(onDismissRequest = dismiss) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(text, bold = true)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Action(stringResource(R.string.craka_cancel), onClick = dismiss)
                Action(stringResource(confirmLabel), highlight = true, onClick = confirm)
            }
        }
    }
}

@Composable
private fun ServerRequired(openProfiles: () -> Unit) {
    SurfaceCard(Modifier.fillMaxWidth()) {
        CrakaText(stringResource(R.string.craka_edit_profile_first), color = Muted)
        Action(stringResource(R.string.craka_profiles), onClick = openProfiles)
    }
}

@Composable
internal fun RemoteShellScreen(runtime: Runtime, store: ProfileStore, openProfiles: () -> Unit) {
    val profile = store.selected
    if (profile?.connectable != true) {
        ServerRequired(openProfiles)
        return
    }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var remote by remember { mutableStateOf<RemoteTerminal?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var keyPanel by remember { mutableStateOf(true) }
    var renderer by remember { mutableStateOf<NativeTerminalView?>(null) }
    var sink by remember { mutableStateOf<KeyboardSink?>(null) }
    LaunchedEffect(profile.id, retry) {
        remote = null
        message = null
        var opened: RemoteTerminal? = null
        try {
            withContext(Dispatchers.IO) {
                check(TerminalLibrary.available)
                opened = openRemoteTerminal(profile, store.secret(profile.id)) {
                    scope.launch { message = resources.getString(R.string.craka_disconnected) }
                }
            }
            remote = opened
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = context.sshMessage(e, R.string.craka_ssh_fail)
        } finally {
            withContext(Dispatchers.IO + NonCancellable) { opened?.close() }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            sink?.hide()
            if (runtime.keyboard.target === renderer) runtime.keyboard.target = null
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        CrakaText(loginLabel(profile), color = Mint, mono = true, maxLines = 1)
        message?.let {
            CrakaText(it, color = Pink)
            Action(stringResource(R.string.craka_retry)) { retry++ }
        }
        val connection = remote
        if (connection == null && message == null) CrakaText(stringResource(R.string.craka_wait), color = Muted)
        if (connection != null) {
            AndroidView(
                factory = { viewContext ->
                    val view = NativeTerminalView(viewContext)
                    val input = KeyboardSink(viewContext, runtime.keyboard)
                    renderer = view
                    sink = input
                    view.onTap = {
                        runtime.keyboard.target = view
                        view.keyboardFocus = true
                        input.show()
                    }
                    FrameLayout(viewContext).apply {
                        addView(view, FrameLayout.LayoutParams(-1, -1))
                        addView(input, FrameLayout.LayoutParams(1, 1))
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth().background(Panel),
                update = { renderer?.session = connection },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action("⌨") {
                    runtime.keyboard.target = renderer
                    renderer?.keyboardFocus = true
                    sink?.toggle()
                }
                Action(if (keyPanel) "−" else "+") { keyPanel = !keyPanel }
                if (keyPanel) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        for ((label, code) in TERMINAL_KEYS) {
                            Action(label) {
                                runtime.keyboard.target = renderer
                                if (code > 0) {
                                    runtime.keyboard.flush()
                                    runtime.keyboard.tap(code)
                                } else {
                                    runtime.keyboard.latch(label.lowercase(), null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val TERMINAL_KEYS = listOf(
    "Esc" to 1, "Tab" to 15, "Ctrl" to 0, "Alt" to 0, "Shift" to 0, "↵" to Keys.KEY_ENTER,
    "↑" to 103, "↓" to 108, "←" to 105, "→" to 106, "Home" to 102, "End" to 107, "PgUp" to 104, "PgDn" to 109,
)

@Composable
internal fun SftpScreen(store: ProfileStore, profiles: () -> Unit) {
    val profile = store.selected
    if (profile?.connectable != true) {
        ServerRequired(profiles)
        return
    }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var connection by remember { mutableStateOf<SftpConnection?>(null) }
    var directory by remember { mutableStateOf("/") }
    var rows by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    var retry by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf<RemoteEntry?>(null) }
    var file by remember { mutableStateOf<RemoteText?>(null) }
    var draft by remember { mutableStateOf("") }
    var discard by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf<FileAction?>(null) }
    var destination by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf<String?>(null) }

    fun open(path: String, client: SftpConnection): Pair<String, List<RemoteEntry>> {
        val resolved = client.realPath(path)
        return resolved to client.list(resolved)
    }

    fun refresh(result: Pair<String, List<RemoteEntry>>) {
        directory = result.first
        rows = result.second
    }

    fun request(work: suspend (SftpConnection) -> Unit) {
        val client = connection ?: return
        if (busy) return
        busy = true
        status = null
        scope.launch {
            try {
                work(client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = context.sshMessage(e, R.string.craka_sftp_fail)
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(profile.id, retry) {
        var session: com.jcraft.jsch.Session? = null
        connection = null
        busy = true
        status = null
        try {
            val (client, initial) = withContext(Dispatchers.IO) {
                val connected = connectSsh(profile, store.secret(profile.id)).also { session = it }
                val client = SftpConnection(connected)
                client to open(profile.directory, client)
            }
            connection = client
            refresh(initial)
            busy = false
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = context.sshMessage(e, R.string.craka_sftp_fail)
        } finally {
            withContext(Dispatchers.IO + NonCancellable) { session?.disconnect() }
            busy = false
        }
    }

    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) request { client ->
            refresh(withContext(Dispatchers.IO) {
                val target = childPath(directory, context.displayName(uri))
                requireNotNull(context.contentResolver.openInputStream(uri)).use { client.upload(it, target) }
                open(directory, client)
            })
        }
    }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = downloading
        downloading = null
        if (uri != null && source != null) request { client ->
            withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openOutputStream(uri)).use { client.download(source, it) }
            }
            status = resources.getString(R.string.craka_done)
        }
    }
    val editing = file
    if (editing != null) {
        fun leave() { if (editing.text == draft) file = null else discard = true }
        BackHandler { if (!busy) leave() }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CrakaText(editing.path, mono = true, color = Mint, maxLines = 2)
            status?.let { CrakaText(it, color = Blue) }
            Box(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Field(draft, { if (!busy) draft = it }, "", Modifier.fillMaxWidth(), lines = 10)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(stringResource(R.string.craka_close), enabled = !busy, onClick = ::leave)
                Action(stringResource(R.string.craka_save), highlight = true, enabled = draft != editing.text && !busy) {
                    request { client ->
                        val text = draft
                        withContext(Dispatchers.IO) { client.saveText(editing, text) }
                        file = RemoteText(editing.path, text, text.encodeToByteArray())
                        status = resources.getString(R.string.craka_done)
                    }
                }
            }
        }
        if (discard) ConfirmDialog(stringResource(R.string.craka_deny_exit), { discard = false }, R.string.craka_close) {
            discard = false
            file = null
        }
        return
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        CrakaText(profile.label + " · " + directory, color = Mint, mono = true, maxLines = 2)
        status?.let { CrakaText(it, color = Blue) }
        if (busy) CrakaText(stringResource(R.string.craka_wait), color = Muted)
        if (connection == null && !busy) Action(stringResource(R.string.craka_retry)) { retry++ }
        if (connection != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Action(stringResource(R.string.craka_up), enabled = directory != "/" && !busy) {
                    request { client -> refresh(withContext(Dispatchers.IO) { open("$directory/..", client) }) }
                }
                Action(stringResource(R.string.craka_refresh), enabled = !busy) {
                    request { client -> refresh(withContext(Dispatchers.IO) { open(directory, client) }) }
                }
                Action(stringResource(R.string.craka_upload), enabled = !busy) { upload.launch(arrayOf("*/*")) }
                Action(stringResource(R.string.craka_mkdir), enabled = !busy) {
                    destination = ""
                    action = FileAction.Folder
                }
                Action(stringResource(R.string.craka_retry), enabled = !busy) { retry++ }
            }
            if (rows.isEmpty() && !busy) CrakaText(stringResource(R.string.craka_empty_dir), color = Muted)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(rows, key = { it.name }) { row ->
                    Row(
                        Modifier.fillMaxWidth().then(if (LocalCrakaCli.current) Modifier.cliChrome(control = true) else Modifier.background(Panel, Rounded)).clickable(enabled = !busy) {
                            if (row.isDirectory) {
                                request { client -> refresh(withContext(Dispatchers.IO) { open(remoteChild(directory, row.name), client) }) }
                            } else menu = row
                        }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CrakaText(row.name, Modifier.weight(1f), color = if (row.isDirectory) Blue else Ink, maxLines = 2)
                        CrakaText(if (row.isDirectory) stringResource(R.string.craka_sftp_folder)
                            else android.text.format.Formatter.formatShortFileSize(context, row.size), color = Muted, size = 11)
                        if (row.isDirectory) Action("⋯", enabled = !busy) { menu = row }
                    }
                }
            }
        }
    }
    menu?.let { row ->
        Dialog(onDismissRequest = { menu = null }) {
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(row.name, bold = true)
                val path = remoteChild(directory, row.name)
                if (!row.isDirectory) {
                    Action(stringResource(R.string.craka_edit), Modifier.fillMaxWidth()) {
                        menu = null
                        request { client ->
                            val opened = withContext(Dispatchers.IO) { client.readText(path) }
                            file = opened
                            draft = opened.text
                        }
                    }
                    Action(stringResource(R.string.craka_download), Modifier.fillMaxWidth()) {
                        menu = null
                        downloading = path
                        download.launch(row.name)
                    }
                    Action(stringResource(R.string.craka_copy), Modifier.fillMaxWidth()) {
                        menu = null
                        destination = row.name
                        action = FileAction.Copy(path)
                    }
                }
                Action(stringResource(R.string.craka_rename), Modifier.fillMaxWidth()) {
                    menu = null
                    destination = row.name
                    action = FileAction.Move(path)
                }
            }
        }
    }
    action?.let { operation ->
        Dialog(onDismissRequest = { action = null }) {
            SurfaceCard(Modifier.fillMaxWidth()) {
                LabeledField(R.string.craka_remote_dest, destination) { destination = it }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Action(stringResource(R.string.craka_cancel)) { action = null }
                    Action(stringResource(R.string.craka_save), enabled = destination.isNotBlank(), highlight = true) {
                        val target = destination
                        action = null
                        request { client ->
                            refresh(withContext(Dispatchers.IO) {
                                val path = childPath(directory, target)
                                when (operation) {
                                    FileAction.Folder -> client.makeDirectory(path)
                                    is FileAction.Copy -> client.copy(operation.source, path, context.cacheDir)
                                    is FileAction.Move -> client.move(operation.source, path)
                                }
                                open(directory, client)
                            })
                        }
                    }
                }
            }
        }
    }
}

private sealed interface FileAction {
    data object Folder : FileAction
    data class Copy(val source: String) : FileAction
    data class Move(val source: String) : FileAction
}

private fun loginLabel(profile: ServerProfile) = profile.user + "@" + profile.host
private fun remoteChild(directory: String, name: String) = directory.trimEnd('/') + "/" + name

private fun Context.displayName(uri: Uri): String {
    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    return requireNotNull(name?.substringAfterLast('/')?.takeIf { it.isNotBlank() })
}

private fun Context.sshMessage(e: Exception, resource: Int): String = when {
    e is SftpUiException -> getString(e.resource)
    e.message.orEmpty().contains("HostKey", ignoreCase = true) -> getString(R.string.craka_fingerprint_mismatch)
    else -> getString(resource, e.localizedMessage.orEmpty().take(240))
}
