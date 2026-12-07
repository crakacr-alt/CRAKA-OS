package dev.omalauncher.craka

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val LocalCrakaCli = staticCompositionLocalOf { false }
internal val CliAccent = Color(0xFFA8F478)
internal val CliCyan = Color(0xFF85D9E7)
internal val CliBorder = Color(0xFF426873)
internal val CliSurface = Color(0xFF0B171F)
internal val Ink = Color(0xFFF0F4FF)
internal val Muted = Color(0xFF9AABC7)
internal val Blue = Color(0xFFA8C5FF)
internal val Mint = Color(0xFF7FE4BF)
internal val Pink = Color(0xFFFFADB3)
internal val Violet = Color(0xFFCFBAFF)
internal val Backdrop = Color(0xFF0B0F19)
internal val Panel = Color(0xFF151D2B)
internal val Line = Color(0xFF2D3A54)
internal val Rounded = RoundedCornerShape(16.dp)
private val ControlShape = RoundedCornerShape(12.dp)
private val SelectedControl = Color(0xFF183D46)

@Composable
internal fun CrakaText(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 14,
    color: Color = Ink,
    bold: Boolean = false,
    mono: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text, modifier,
        style = TextStyle(
            color = color, fontSize = size.sp, lineHeight = (size + 5).sp,
            fontFamily = if (mono || LocalCrakaCli.current) FontFamily.Monospace else FontFamily.SansSerif,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        ),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun SurfaceCard(
    modifier: Modifier = Modifier,
    color: Color = Panel,
    action: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cli = LocalCrakaCli.current
    val shape = if (cli) RectangleShape else Rounded
    val tap = if (action == null) Modifier
    else Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = action)
    Column(
        modifier.clip(shape).background(if (cli) CliSurface else color).border(1.dp, if (cli) CliBorder else Line, shape).then(tap).padding(if (cli) 9.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
internal fun Action(
    text: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val cli = LocalCrakaCli.current
    val shape = if (cli) RectangleShape else ControlShape
    Box(
        modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).clip(shape)
            .background(if (cli) if (highlight && enabled) Color(0xFF21342A) else Color.Transparent else if (highlight) SelectedControl else Panel)
            .then(if (cli && !highlight) Modifier else Modifier.border(1.dp, if (cli) CliAccent else if (enabled && highlight) Mint.copy(alpha = .58f) else Line, shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        CrakaText(if (cli) "[ $text ]" else text, color = if (!enabled) Muted else if (cli) CliAccent else Ink, size = 13, bold = !cli || highlight, maxLines = 2)
    }
}
