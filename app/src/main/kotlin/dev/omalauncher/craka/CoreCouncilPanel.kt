package dev.omalauncher.craka

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.omalauncher.R
import dev.omalauncher.Runtime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun councilPartnerModel(primary: ModelSettings, installed: Set<String>): String? {
    if (!primary.onPhone) return null
    return listOf("qwen3.5-0.8b", "qwen3.5-2b", "qwen3.5-4b")
        .firstOrNull { it != primary.model && it in installed }
}

internal fun councilModelFor(primary: ModelSettings, partner: String?, role: CoreRole): ModelSettings =
    if (primary.onPhone && partner != null && role in setOf(CoreRole.Architect, CoreRole.Reviewer)) {
        primary.copy(model = partner)
    } else primary

@Composable
internal fun CoreCouncilDialog(runtime: Runtime, settings: ModelSettings, initial: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var request by rememberSaveable { mutableStateOf(initial.take(MAX_AGENT_TASK)) }
    var usePartner by rememberSaveable { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<CoreRun?>(null) }
    val events = remember { mutableStateListOf<CoreEvent>() }
    val running = runtime.linuxRunning
    val installed by produceState(emptySet<String>(), settings, running) {
        value = if (settings.onPhone && running) withContext(Dispatchers.IO) {
            CoreModels.all(context).filter { it.installed(runtime.proot) }.mapTo(HashSet()) { it.id }
        } else emptySet()
    }
    val partner = councilPartnerModel(settings, installed)
    val busy = job != null
    val ready = settings.uri() != null && (!settings.onPhone || running && settings.model in installed)

    fun start() {
        if (job != null || !ready || request.isBlank()) return
        val task = request.trim()
        val second = partner.takeIf { usePartner }
        result = null
        error = null
        events.clear()
        job = scope.launch {
            try {
                val notes = withContext(Dispatchers.IO) {
                    if (settings.onPhone && memoryTerms(task).isNotEmpty() &&
                        context.getSharedPreferences("craka-core", android.content.Context.MODE_PRIVATE)
                            .getBoolean("use_notes", false)) {
                        CoreStore(context).use { it.referenceNotes(task) }
                    } else emptyList()
                }
                result = CoreOrchestrator().run(
                    task, CoreMode.Council, setOf(CoreRole.Architect, CoreRole.Developer, CoreRole.Reviewer), notes,
                    choose = { role -> councilModelFor(settings, second, role).model },
                    ai = { role, instruction, data, tokens ->
                        CoreInference.complete(runtime, context, councilModelFor(settings, second, role),
                            listOf(Message("system", instruction), Message("user", data)), maxTokens = tokens)
                    },
                    event = { events += it },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = resources.getString(R.string.craka_ai_fail, e.localizedMessage.orEmpty().take(240))
            } finally {
                job = null
            }
        }
    }

    Dialog(onDismissRequest = { if (!busy) onClose() }) {
        SurfaceCard(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CrakaText(stringResource(R.string.craka_core_council), size = 17, bold = true)
                CrakaText(stringResource(R.string.craka_core_council_hint), color = Muted)
                CrakaText(settings.model, mono = true, color = Mint)
                if (partner != null) {
                    Action(stringResource(R.string.craka_core_council_partner), highlight = usePartner, enabled = !busy) {
                        usePartner = !usePartner
                    }
                    if (usePartner) CrakaText(partner, mono = true, color = Violet)
                }
                Field(request, { request = it.take(MAX_AGENT_TASK) }, stringResource(R.string.craka_auto_draft), lines = 4)
                if (!ready) CrakaText(stringResource(R.string.craka_local_setup), color = Pink)
                if (busy) CrakaText(stringResource(R.string.craka_wait), color = Mint)
                error?.let { CrakaText(it, color = Pink, maxLines = 4) }
                events.forEach { event ->
                    SurfaceCard(Modifier.fillMaxWidth(), color = ConsoleSurface) {
                        CrakaText(listOf(event.role.name, event.model).filter(String::isNotBlank).joinToString(" · "),
                            color = Mint, bold = true, mono = true)
                        SelectionContainer { CrakaText(event.text, mono = true) }
                    }
                }
                result?.let { answer ->
                    answer.reviewPassed?.let { passed ->
                        CrakaText(stringResource(if (passed) R.string.craka_core_council_approved else R.string.craka_core_council_unapproved),
                            color = if (passed) Mint else Pink)
                    }
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        SelectionContainer { CrakaText(answer.result, mono = true) }
                    }
                    Action(stringResource(android.R.string.copy)) {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                            ClipData.newPlainText(resources.getString(R.string.craka_core_council), answer.result))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (busy) Action(stringResource(R.string.craka_cancel), Modifier.weight(1f)) { job?.cancel() }
                else {
                    Action(stringResource(R.string.craka_send), Modifier.weight(1f), highlight = true,
                        enabled = ready && request.isNotBlank(), onClick = ::start)
                    Action(stringResource(android.R.string.ok), Modifier.weight(1f), onClick = onClose)
                }
            }
        }
    }
}
