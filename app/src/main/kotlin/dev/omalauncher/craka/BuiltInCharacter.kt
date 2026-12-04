package dev.omalauncher.craka

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate

private val foxGold = Color(0xffeaa755)
private val foxLight = Color(0xffffdb9e)
private val foxCream = Color(0xfffce8d0)
private val foxDark = Color(0xff392b48)

@Composable
internal fun BuiltInCharacter(pose: CharacterPose, animate: Boolean, modifier: Modifier) {
    val target = when (pose) {
        CharacterPose.Jump, CharacterPose.Play -> -.12f
        CharacterPose.Sit, CharacterPose.Sleep -> .08f
        else -> 0f
    }
    val shift by animateFloatAsState(target, tween(if (animate) 230 else 0), label = "fox pose")
    val lean = when (pose) {
        CharacterPose.Walk, CharacterPose.Listen -> 9f
        CharacterPose.Fall -> 38f
        CharacterPose.Laugh -> -10f
        else -> 0f
    }
    val tilt by animateFloatAsState(lean, tween(if (animate) 210 else 0), label = "fox tilt")
    Canvas(modifier) {
        val length = size.minDimension
        val unit = length / 100f
        val origin = Offset((size.width - length) / 2, (size.height - length) / 2)
        fun point(x: Float, y: Float) = origin + Offset(x * unit, y * unit)
        fun DrawScope.ellipse(color: Color, x: Float, y: Float, width: Float, height: Float) =
            drawOval(color, point(x, y), Size(width * unit, height * unit))
        translate(top = shift * length) {
            rotate(tilt, pivot = center) {
                ellipse(Color(0xff775363), 58f, 60f, 28f, 20f)
                ellipse(foxGold, 61f, 53f, 26f, 21f)
                ellipse(foxCream, 72f, 52f, 16f, 14f)
                ellipse(foxGold, 33f, 56f, 35f, 27f)
                ellipse(foxCream, 40f, 58f, 22f, 19f)
                val silhouette = Path().apply {
                    moveTo(point(24f, 51f).x, point(24f, 51f).y)
                    val a = point(19f, 18f); val b = point(41f, 30f); val c = point(59f, 30f)
                    val d = point(81f, 18f); val e = point(77f, 51f)
                    lineTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); lineTo(e.x, e.y)
                    close()
                }
                drawPath(silhouette, Brush.verticalGradient(listOf(foxLight, foxGold), origin.y + 17 * unit, origin.y + 58 * unit))
                ellipse(Color(0xff9b6175), 24f, 25f, 12f, 16f)
                ellipse(Color(0xff9b6175), 65f, 25f, 12f, 16f)
                ellipse(foxGold, 21f, 33f, 58f, 36f)
                ellipse(foxCream, 25f, 51f, 27f, 16f)
                ellipse(foxCream, 48f, 51f, 27f, 16f)
                for (x in listOf(39f, 61f)) {
                    val closed = pose in setOf(CharacterPose.Sleep, CharacterPose.Laugh, CharacterPose.Cry)
                    if (closed) drawLine(foxDark, point(x - 3, 47f), point(x + 3, 46f), 1.8f * unit)
                    else drawCircle(foxDark, 2.5f * unit, point(x, 46f))
                }
                ellipse(foxDark, 46f, 51f, 8f, 5f)
                when (pose) {
                    CharacterPose.Speak, CharacterPose.Laugh, CharacterPose.Eat -> ellipse(foxDark, 46f, 58f, 8f, 5f)
                    CharacterPose.Cry -> {
                        ellipse(Color(0xff8cdfff), 37f, 49f, 3f, 7f)
                        ellipse(Color(0xff8cdfff), 60f, 49f, 3f, 7f)
                    }
                    else -> drawLine(foxDark, point(48f, 59f), point(52f, 59f), 1.1f * unit)
                }
            }
        }
    }
}
