package dev.omalauncher.craka

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

internal val ConsoleBase = Color(0xFF0B151A)
internal val ConsoleSurface = Color(0xFF122027)
internal val ConsoleEdge = Color(0xFF28434A)

@Composable
internal fun ConsoleGrid(modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .background(Brush.verticalGradient(listOf(Color(0xFF13232B), ConsoleBase, Color(0xFF101A20))))
            .drawBehind {
                val step = 23.dp.toPx()
                val color = Color(0x145DABA3)
                for (column in 0..(size.width / step).toInt()) {
                    val x = column * step
                    drawLine(color, Offset(x, 0f), Offset(x, size.height))
                }
                for (row in 0..(size.height / step).toInt()) {
                    val y = row * step
                    drawLine(color, Offset(0f, y), Offset(size.width, y))
                }
            },
        content = content,
    )
}

@Composable
internal fun ConsoleInput(
    text: String,
    update: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    submit: () -> Unit,
) {
    BasicTextField(
        text, { update(it.take(MAX_AGENT_TASK)) },
        modifier.clip(RoundedCornerShape(18.dp)).background(ConsoleSurface).border(1.dp, ConsoleEdge, RoundedCornerShape(18.dp)).heightIn(min = 48.dp, max = 120.dp),
        textStyle = TextStyle(color = Ink, fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 21.sp),
        cursorBrush = SolidColor(Mint),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { submit() }),
        decorationBox = { input ->
            Box(Modifier.fillMaxWidth().padding(11.dp), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) CrakaText(placeholder, color = Muted, size = 13)
                input()
            }
        },
    )
}

internal const val CONSOLE_SESSION_LIMIT = 6

internal data class ConsoleSession(val id: Int, val messages: List<Message> = emptyList()) {
    val title get() = messages.firstOrNull { it.role == "user" }?.text?.lineSequence()?.firstOrNull()?.take(25)
}

internal class ConsoleSessions(context: Context) {
    private val prefs = context.getSharedPreferences("craka-console", Context.MODE_PRIVATE)

    fun read(): List<ConsoleSession> = runCatching {
        val raw = JSONArray(prefs.getString("sessions", "[]"))
        List(raw.length().coerceAtMost(CONSOLE_SESSION_LIMIT)) { index ->
            val entry = raw.getJSONObject(index)
            val turns = entry.getJSONArray("messages")
            val messages = List(turns.length().coerceAtMost(40)) { turn ->
                val data = turns.getJSONObject(turn)
                Message(data.getString("role"), data.getString("content"))
            }.filter { it.role == "user" || it.role == "assistant" }
            ConsoleSession(entry.getInt("id"), messages)
        }.distinctBy { it.id }
    }.getOrDefault(emptyList()).ifEmpty { listOf(ConsoleSession(1)) }

    fun active(): Int = prefs.getInt("active", 1)

    fun save(sessions: List<ConsoleSession>, active: Int) {
        val data = JSONArray(sessions.map { session ->
            val history = session.messages.takeLast(40).map { it.copy(text = it.text.take(MAX_AGENT_TASK)).json() }
            JSONObject().put("id", session.id).put("messages", JSONArray(history))
        })
        prefs.edit().putString("sessions", data.toString()).putInt("active", active).apply()
    }
}
