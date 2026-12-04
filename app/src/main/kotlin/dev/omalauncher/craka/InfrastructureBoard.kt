package dev.omalauncher.craka

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import dev.omalauncher.Runtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun InfrastructureBoard(runtime: Runtime, store: ProfileStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles by store.profiles.collectAsState()
    val active by store.active.collectAsState()
    val available = profiles.filter(ServerProfile::connectable)
    var hostId by rememberSaveable { mutableStateOf(active) }
    val host = available.firstOrNull { it.id == hostId } ?: available.firstOrNull()
    var kind by rememberSaveable { mutableStateOf(InfrastructureKind.Docker) }
    var draft by remember { mutableStateOf(InfraDraft()) }
    var description by rememberSaveable { mutableStateOf("") }
    var listing by remember { mutableStateOf(emptyList<InfraResource>()) }
    var output by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var planned by remember { mutableStateOf<List<String>?>(null) }
    var selectHost by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf(false) }

    fun run(job: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        output = ""
        scope.launch {
            try {
                job()
            } catch (e: TimeoutCancellationException) {
                output = e.localizedMessage.orEmpty().take(240)
                error = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                output = e.localizedMessage.orEmpty().take(240)
                error = true
            } finally {
                busy = false
            }
        }
    }

    suspend fun ssh(target: ServerProfile, args: List<String>): InfraExecution {
        val secret = withContext(Dispatchers.IO) { store.secret(target.id) }
        return runInfrastructure(target, secret, args)
    }

    fun list() {
        val target = host ?: return
        run {
            val result = ssh(target, infrastructureList(kind))
            if (result.code == 0) listing = parseInfrastructureResources(kind, result.output)
            else {
                output = "SSH " + result.code + "\n" + result.output
                error = true
            }
        }
    }

    fun change(name: String, start: Boolean) {
        val target = host ?: return
        run {
            val result = ssh(target, infrastructurePower(kind, name, start))
            output = result.output
            error = result.code != 0
            if (!error) {
                val refreshed = ssh(target, infrastructureList(kind))
                if (refreshed.code == 0) listing = parseInfrastructureResources(kind, refreshed.output)
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in InfrastructureKind.entries) {
                Action(stringResource(item.title), Modifier.weight(1f), highlight = kind == item, enabled = !busy) {
                    kind = item
                    listing = emptyList()
                    output = ""
                    planned = null
                }
            }
        }
        if (host == null) {
            CrakaText(stringResource(R.string.craka_auto_none), color = Muted)
            Action(stringResource(R.string.craka_servers)) { CrakaActivity.open(context, CrakaActivity.SERVERS) }
        } else {
            SurfaceCard(Modifier.fillMaxWidth()) {
                CrakaText(stringResource(R.string.craka_auto_server), color = Muted, size = 12)
                Action(host.label, Modifier.fillMaxWidth(), enabled = !busy && available.size > 1) { selectHost = true }
                CrakaText(stringResource(R.string.craka_auto_requirements), color = Muted, size = 12)
                Action(stringResource(R.string.craka_auto_refresh), Modifier.fillMaxWidth(), enabled = !busy, onClick = ::list)
                for (resource in listing) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Column(Modifier.weight(1f)) {
                            CrakaText(resource.name, mono = true, maxLines = 1, bold = true)
                            if (resource.status.isNotBlank()) CrakaText(resource.status, color = Muted, maxLines = 1, size = 11)
                        }
                        Action(stringResource(R.string.craka_auto_start), enabled = !busy) { change(resource.name, true) }
                        Action(stringResource(R.string.craka_auto_stop), enabled = !busy) { change(resource.name, false) }
                    }
                }
            }
            SurfaceCard(Modifier.fillMaxWidth()) {
                Field(description, { description = it.take(3000) }, stringResource(R.string.craka_auto_description),
                    Modifier.fillMaxWidth(), lines = 2)
                Action(stringResource(R.string.craka_auto_plan), Modifier.fillMaxWidth(), enabled = !busy && description.isNotBlank()) {
                    val request = description.trim()
                    run {
                        val response = localAutomationPlan(runtime, context, infrastructurePlanInstruction(kind), request)
                        draft = parseInfrastructurePlan(kind, response)
                    }
                }
                Field(draft.name, { draft = draft.copy(name = it.take(63)) }, stringResource(R.string.craka_auto_name), Modifier.fillMaxWidth())
                if (kind == InfrastructureKind.Docker) {
                    CrakaText(stringResource(R.string.craka_auto_image), color = Muted, size = 12)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (template in ContainerTemplate.entries) {
                            Action(template.label, Modifier.weight(1f), highlight = template == draft.template, enabled = !busy) {
                                draft = draft.copy(template = template)
                            }
                        }
                    }
                } else {
                    Field(draft.iso, { draft = draft.copy(iso = it.take(114)) }, stringResource(R.string.craka_auto_iso), Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        for ((label, field, patch) in listOf(
                            Triple(R.string.craka_auto_memory, draft.memory, { v: String -> draft.copy(memory = v) }),
                            Triple(R.string.craka_auto_cpu, draft.cpu, { v: String -> draft.copy(cpu = v) }),
                            Triple(R.string.craka_auto_disk, draft.disk, { v: String -> draft.copy(disk = v) }),
                        )) {
                            Column(Modifier.weight(1f)) {
                                CrakaText(stringResource(label), color = Muted, size = 11)
                                Field(field, { draft = patch(it.filter(Char::isDigit).take(6)) }, "", Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                Action(stringResource(R.string.craka_auto_review), Modifier.fillMaxWidth(), highlight = true, enabled = !busy) {
                    planned = runCatching { infrastructureCreate(kind, draft) }.getOrNull()
                    error = planned == null
                    output = ""
                }
            }
        }
        if (busy) CrakaText(stringResource(R.string.craka_wait), color = Muted)
        if (error || output.isNotBlank()) {
            CrakaText(if (output.isBlank()) stringResource(R.string.craka_auto_invalid) else output.take(6000),
                color = if (error) Pink else Muted, mono = true)
        }
    }

    if (selectHost) {
        Dialog(onDismissRequest = { selectHost = false }) {
            SurfaceCard(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                for (profile in available) {
                    Action(profile.label, Modifier.fillMaxWidth()) {
                        hostId = profile.id
                        listing = emptyList()
                        output = ""
                        selectHost = false
                    }
                }
            }
        }
    }
    val command = planned
    if (command != null && host != null) {
        Dialog(onDismissRequest = { planned = null }) {
            SurfaceCard(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                CrakaText(host.label, bold = true)
                CrakaText(infrastructureCommand(command), color = Muted, mono = true, size = 12)
                Action(stringResource(R.string.craka_auto_create_resource), Modifier.fillMaxWidth(), highlight = true) {
                    val target = host
                    planned = null
                    run {
                        val result = ssh(target, command)
                        output = result.output
                        error = result.code != 0
                        if (!error) {
                            val refreshed = ssh(target, infrastructureList(kind))
                            if (refreshed.code == 0) listing = parseInfrastructureResources(kind, refreshed.output)
                        }
                    }
                }
            }
        }
    }
}
