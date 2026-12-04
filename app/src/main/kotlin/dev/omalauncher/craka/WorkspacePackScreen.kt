package dev.omalauncher.craka

import android.util.Log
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
import dev.omalauncher.theme.Style
import dev.omalauncher.ui.settings.SettingsPage
import dev.omalauncher.widgets.lang.OwlKind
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
    var makeDefault by rememberSaveable { mutableStateOf(false) }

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
            } catch (e: WorkspacePackImportError) {
                error = e.label
            } catch (e: Exception) {
                Log.w("CRAKA Workspace", "Workspace operation failed", e)
                error = errorLabel
            } finally {
                working = false
            }
        }
    }

    fun packFromLink(value: String) = loadWorkspacePackLink(value, { asset -> readBundledWorkspacePack(context, asset) })

    fun preview(loader: () -> WorkspacePack) = task(R.string.craka_pack_file_error) {
        val pack = withContext(Dispatchers.IO) { loader() }
        pending = pack
        result = null
        linuxInstalled = false
        usePanel = !runtime.gestures.swipeDown.endsWith(".owl")
        makeDefault = pack.skin != null
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) preview { readWorkspaceFile(context, uri, ::packFromLink) }
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = cameraPhoto?.let(Uri::parse)
        cameraPhoto = null
        val photo = File(context.cacheDir, "share/workspace-qr.jpg")
        if (success && uri != null) {
            preview {
                try {
                    packFromLink(readWorkspaceQr(context, uri))
                } finally {
                    photo.delete()
                }
            }
        } else {
            photo.delete()
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SurfaceCard(Modifier.fillMaxWidth()) {
            CrakaText(stringResource(R.string.craka_pack_intro), color = Muted)
            Field(link, { link = it.take(2048) }, stringResource(R.string.craka_pack_link), Modifier.fillMaxWidth())
            Action(stringResource(R.string.craka_pack_load), Modifier.fillMaxWidth(), enabled = !working && link.isNotBlank()) {
                val url = link.trim()
                preview { packFromLink(url) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Action(stringResource(R.string.craka_pack_scan), Modifier.weight(1f), enabled = !working) {
                    try {
                        val photo = File(context.cacheDir, "share/workspace-qr.jpg")
                        photo.parentFile?.mkdirs()
                        if (photo.exists()) check(photo.delete())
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
                preview { readBundledWorkspacePack(context) }
            }
            Action(stringResource(R.string.craka_borealis_builtin), Modifier.fillMaxWidth(), enabled = !working) {
                preview { readBundledWorkspacePack(context, WorkspacePack.BOREALIS) }
            }
        }
        if (working) CrakaText(stringResource(R.string.craka_pack_working), color = Blue)
        error?.let { CrakaText(stringResource(it), color = Pink) }
        pending?.let { pack ->
            val installed = result
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(pack.title, color = Ink, size = 21, bold = true)
                CrakaText(stringResource(R.string.craka_pack_theme, stringResource(pack.material.label), pack.strength), color = Violet)
                if (pack.skin == WorkspaceSkin.Borealis) CrakaText(stringResource(R.string.craka_borealis_description), color = Mint)
                for (component in pack.components) CrakaText(stringResource(component.label), color = Muted)
                if (pack.linux.isNotEmpty()) CrakaText(pack.linux.joinToString(" · "), color = Mint, size = 12)
                if (installed == null) {
                    if (pack.skin != null && pack.components.any { it.kind == OwlKind.Widget }) {
                        Action(
                            stringResource(if (makeDefault) R.string.craka_pack_start_on else R.string.craka_pack_start_off),
                            Modifier.fillMaxWidth(), highlight = makeDefault, enabled = !working,
                        ) { makeDefault = !makeDefault }
                    }
                    if (pack.components.any { it.kind == OwlKind.Panel }) {
                        Action(
                            stringResource(if (usePanel) R.string.craka_pack_panel_on else R.string.craka_pack_panel_off),
                            Modifier.fillMaxWidth(), highlight = usePanel, enabled = !working,
                        ) { usePanel = !usePanel }
                    }
                    Action(stringResource(R.string.craka_pack_install), Modifier.fillMaxWidth(), highlight = true, enabled = !working) {
                        task(R.string.craka_pack_install_error) {
                            val installation = installWorkspacePack(context, runtime, pack, usePanel, makeDefault)
                            result = installation
                            if (makeDefault && installation.page != null) MainActivity.openWorkspace(context, installation.page)
                        }
                    }
                } else {
                    CrakaText(stringResource(R.string.craka_pack_done), color = Mint, bold = true)
                    if (installed.quickPanel != null && usePanel) CrakaText(stringResource(R.string.craka_pack_panel_ready), color = Muted)
                    Action(stringResource(R.string.craka_pack_open), Modifier.fillMaxWidth(), highlight = true, enabled = !working) {
                        MainActivity.openWorkspace(context, installed.page)
                    }
                    val page = installed.page
                    if (page != null && page in 1..99 && runtime.style.style[Style.HOME_PAGE] != page) {
                        Action(stringResource(R.string.craka_pack_default), Modifier.fillMaxWidth(), enabled = !working) {
                            runtime.style.update { it.with(Style.HOME_PAGE, page) }
                            MainActivity.openWorkspace(context, page)
                        }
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
