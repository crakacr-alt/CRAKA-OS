package dev.omalauncher.craka

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.omalauncher.MainActivity
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.AGENTS
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun WorkspacePackScreen(runtime: Runtime, initialLink: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by rememberSaveable { mutableStateOf(initialLink) }
    var cameraPhoto by rememberSaveable { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<WorkspacePack?>(null) }
    var result by remember { mutableStateOf<WorkspaceInstallation?>(null) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    var linuxInstalled by remember { mutableStateOf(false) }
    var usePanel by rememberSaveable { mutableStateOf(false) }

    fun task(errorLabel: Int, block: suspend () -> Unit) {
        if (working) return
        working = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: TimeoutCancellationException) {
                error = errorLabel
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = errorLabel
            } finally {
                working = false
            }
        }
    }

    fun preview(loader: () -> WorkspacePack) = task(R.string.craka_pack_load_error) {
        val pack = withContext(Dispatchers.IO) { loader() }
        pending = pack
        result = null
        linuxInstalled = false
        usePanel = !runtime.gestures.swipeDown.endsWith(".owl")
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) preview { readWorkspaceFile(context, uri) }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = cameraPhoto?.let(Uri::parse)
        cameraPhoto = null
        if (success && uri != null) preview {
            try {
                downloadWorkspacePack(workspaceQrLink(context, uri))
            } finally {
                File(context.cacheDir, "share/workspace-qr.jpg").delete()
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(stringResource(R.string.craka_pack_intro), color = Muted)
            Field(link, { link = it.take(2048) }, stringResource(R.string.craka_pack_link), Modifier.fillMaxWidth())
            Action(stringResource(R.string.craka_pack_load), Modifier.fillMaxWidth(), enabled = !working && link.isNotBlank()) {
                val url = link.trim()
                preview { downloadWorkspacePack(url) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Action(stringResource(R.string.craka_pack_scan), Modifier.weight(1f), enabled = !working) {
                    try {
                        val photo = File(context.cacheDir, "share/workspace-qr.jpg")
                        photo.parentFile?.mkdirs()
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", photo)
                        cameraPhoto = uri.toString()
                        takePhoto.launch(uri)
                    } catch (e: Exception) {
                        cameraPhoto = null
                        error = R.string.craka_pack_camera_error
                    }
                }
                Action(stringResource(R.string.craka_pack_file), Modifier.weight(1f), enabled = !working) {
                    pickFile.launch(arrayOf("*/*"))
                }
            }
            Action(stringResource(R.string.craka_pack_starter), Modifier.fillMaxWidth(), enabled = !working) {
                preview {
                    context.assets.open(WorkspacePack.STARTER).use { WorkspacePack.parse(it.readBoundedBytes(WorkspacePack.MAX_BYTES + 1)) }
                }
            }
        }
        if (working) CrakaText(stringResource(R.string.craka_pack_working), color = Blue)
        error?.let { CrakaText(stringResource(it), color = Pink) }
        pending?.let { pack ->
            val installed = result
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(pack.title, color = Ink, size = 21, bold = true)
                CrakaText(stringResource(R.string.craka_pack_theme, stringResource(pack.material.label), pack.strength), color = Violet)
                for (component in pack.components) CrakaText(stringResource(component.label), color = Muted)
                if (pack.linux.isNotEmpty()) CrakaText(pack.linux.joinToString(" · "), color = Mint, size = 12)
                if (installed == null) {
                    if (WorkspaceComponent.QuickPanel in pack.components) {
                        Action(
                            stringResource(if (usePanel) R.string.craka_pack_panel_on else R.string.craka_pack_panel_off),
                            Modifier.fillMaxWidth(), highlight = usePanel, enabled = !working,
                        ) { usePanel = !usePanel }
                    }
                    Action(stringResource(R.string.craka_pack_install), Modifier.fillMaxWidth(), highlight = true, enabled = !working) {
                        task(R.string.craka_pack_install_error) {
                            result = installWorkspacePack(context, runtime, pack, usePanel)
                        }
                    }
                } else {
                    CrakaText(stringResource(R.string.craka_pack_done), color = Mint, bold = true)
                    if (installed.quickPanel != null && usePanel) CrakaText(stringResource(R.string.craka_pack_panel_ready), color = Muted)
                    Action(stringResource(R.string.craka_pack_open), Modifier.fillMaxWidth(), highlight = true, enabled = !working) {
                        MainActivity.openWorkspace(context, installed.page)
                    }
                    if (pack.linux.isNotEmpty() && !linuxInstalled) {
                        Action(stringResource(R.string.craka_pack_linux), Modifier.fillMaxWidth(), enabled = !working) {
                            if (runtime.linuxRunning) {
                                task(R.string.craka_pack_linux_error) {
                                    check(runtime.pacman.installWorkspacePackages(pack.linux))
                                    linuxInstalled = true
                                }
                            } else {
                                if (!runtime.bootstrap.wanted) runtime.installLinux(AGENTS.filter { it.bin == "opencode" })
                                runtime.openSettings(SettingsPage.Linux)
                            }
                        }
                    }
                    if (linuxInstalled) CrakaText(stringResource(R.string.craka_pack_linux_done), color = Mint)
                }
            }
        }
    }
}

private fun readWorkspaceFile(context: Context, uri: Uri): WorkspacePack {
    val resolver = context.contentResolver
    if (resolver.getType(uri)?.startsWith("image/") != true) {
        val bytes = resolver.openInputStream(uri)?.buffered()?.use { input ->
            input.mark(12)
            val prefix = ByteArray(12)
            val count = input.read(prefix)
            input.reset()
            val png = count >= 4 && prefix[0] == 0x89.toByte() && prefix[1] == 0x50.toByte()
            val jpeg = count >= 3 && prefix[0] == 0xff.toByte() && prefix[1] == 0xd8.toByte()
            val webp = count == 12 && prefix.copyOfRange(8, 12).decodeToString() == "WEBP"
            if (png || jpeg || webp) null else input.readBoundedBytes(WorkspacePack.MAX_BYTES + 1)
        }
        if (bytes != null) return WorkspacePack.parse(bytes)
    }
    return downloadWorkspacePack(workspaceQrLink(context, uri))
}
