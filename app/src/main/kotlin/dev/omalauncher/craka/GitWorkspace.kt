package dev.omalauncher.craka

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.omalauncher.R
import dev.omalauncher.Runtime
import dev.omalauncher.linux.Proot
import dev.omalauncher.linux.shellQuote
import dev.omalauncher.ui.settings.SettingsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.UUID



private data class GitProject(val directory: String, val branch: String, val changes: Int) {
    val path get() = "$PROJECT_PATH/$directory"
}

private data class CloneSource(val url: String, val directory: String)

private fun cloneSource(input: String): CloneSource? {
    val candidate = runCatching { URI(input.trim()) }.getOrNull() ?: return null
    if (candidate.scheme != "https" || candidate.host == null || candidate.userInfo != null ||
        candidate.query != null || candidate.fragment != null
    ) return null
    val name = candidate.path.trimEnd('/').substringAfterLast('/').removeSuffix(".git")
    if (!name.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,90}"))) return null
    return CloneSource(candidate.toASCIIString(), name)
}

private suspend fun git(proot: Proot, command: String): List<String> = withContext(Dispatchers.IO) {
    val process = proot.process("exec git -c core.hooksPath=/dev/null -c core.fsmonitor=false -c http.lowSpeedTime=45 -c http.lowSpeedLimit=128 $command").start()
    try {
        val lines = process.inputStream.bufferedReader().useLines { input ->
            val output = ArrayList<String>(64)
            for (line in input) {
                if (!isActive) throw CancellationException()
                if (output.size < 512) output.add(line.take(600))
            }
            output
        }
        if (process.waitFor() != 0) throw IOException(lines.lastOrNull().orEmpty())
        lines
    } finally {
        if (process.isAlive) process.destroy()
    }
}

private suspend fun listProjects(proot: Proot): List<GitProject> = withContext(Dispatchers.IO) {
    projectDirectories(proot.home).filter { File(it, ".git").exists() }.map { directory ->
        val path = "$PROJECT_PATH/" + directory.name
        val status = git(proot, "-C " + shellQuote(path) + " --no-optional-locks status --short --branch")
        GitProject(directory.name, status.firstOrNull().orEmpty().removePrefix("## "), (status.size - 1).coerceAtLeast(0))
    }
}

private suspend fun cloneProject(proot: Proot, source: CloneSource) {
    withContext(Dispatchers.IO) {
        val projects = projectRoot(proot.home, create = true)
        val root = File(projects, source.directory)
        check(!root.exists() && !java.nio.file.Files.isSymbolicLink(root.toPath()))
        val staged = File(projects, ".craka-clone-" + UUID.randomUUID().toString())
        try {
            git(
                proot, "-c protocol.file.allow=never clone -- " + shellQuote(source.url) + " " +
                    shellQuote("$PROJECT_PATH/" + staged.name),
            )
            java.nio.file.Files.move(staged.toPath(), root.toPath())
        } finally {
            if (staged.exists()) dev.omalauncher.storage.LauncherData.deleteTree(staged)
        }
    }
}

@Composable
internal fun GitWorkspace(runtime: Runtime) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var projects by remember { mutableStateOf<List<GitProject>>(emptyList()) }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    var statusLines by remember { mutableStateOf(emptyList<String>()) }
    var logLines by remember { mutableStateOf(emptyList<String>()) }

    fun request(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
                projects = listProjects(runtime.proot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.localizedMessage.orEmpty().take(360).ifEmpty { resources.getString(R.string.craka_git_error) }
            } finally {
                busy = false
            }
        }
    }

    val ready = runtime.linuxRunning
    LaunchedEffect(ready) { if (ready) request {} }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!ready) {
            CrakaText(stringResource(R.string.craka_linux_off), color = Muted)
            Action(stringResource(R.string.craka_linux_setup)) { runtime.openSettings(SettingsPage.Linux) }
        } else {
            SurfaceCard(Modifier.fillMaxWidth()) {
                LabeledField(R.string.craka_git_url, url) { url = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Action(stringResource(R.string.craka_git_clone), highlight = true, enabled = !busy && url.isNotBlank()) {
                        val source = cloneSource(url)
                        if (source == null) {
                            error = resources.getString(R.string.craka_invalid_url)
                        } else {
                            request { cloneProject(runtime.proot, source); url = "" }
                        }
                    }
                    Action(stringResource(R.string.craka_refresh), enabled = !busy) { request {} }
                }
            }
            if (busy) CrakaText(stringResource(R.string.craka_wait), color = Blue)
            error?.let { CrakaText(it, color = Pink, maxLines = 4) }
            if (projects.isEmpty() && !busy) CrakaText(stringResource(R.string.craka_git_empty), color = Muted)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { CliGithubPanel() }
                items(projects, key = { it.directory }) { project ->
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        CrakaText(project.directory, size = 17, bold = true)
                        CrakaText(project.branch, mono = true, color = Mint, size = 12)
                        CrakaText(stringResource(R.string.craka_git_changes, project.changes), color = Muted)
                        Action("git status / log", Modifier.fillMaxWidth(), enabled = !busy, highlight = selected == project.directory) {
                            selected = project.directory; statusLines = emptyList(); logLines = emptyList()
                            request {
                                val path = shellQuote(project.path)
                                statusLines = git(runtime.proot, "-C $path --no-optional-locks status --short --branch")
                                logLines = git(runtime.proot, "-C $path --no-pager log --oneline -5")
                            }
                        }
                        if (selected == project.directory) {
                            CrakaText("craka:~$ git status --short --branch", color = CliCyan, mono = true, size = 12)
                            for (line in statusLines) CrakaText(line, color = if (line.startsWith("##")) Mint else Ink, mono = true, size = 12)
                            CrakaText("craka:~$ git log --oneline -5", color = CliCyan, mono = true, size = 12)
                            for (line in logLines) CrakaText(line, color = Ink, mono = true, size = 12)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Action(stringResource(R.string.craka_files)) { runtime.openFiles(project.path) }
                            Action(stringResource(R.string.craka_terminal_short)) {
                                runtime.terminal("cd -- " + shellQuote(project.path) + " && exec bash -l", project.directory)
                            }
                        }
                    }
                }
            }
        }
    }
}
