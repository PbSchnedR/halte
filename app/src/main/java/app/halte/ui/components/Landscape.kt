package app.halte.ui.components

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import app.halte.ui.theme.Halte

/** False when the user turned animations off in the system settings. */
@Composable
fun motionAllowed(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

/**
 * The day as a landscape. The sun sinks as the daily time is used: [used] is 0 at dawn, 1 when it is all spent
 * (a calm dusk, never a ruined scene). Purely decorative: always say the same thing in text.
 * The bottom edge is the page colour, so cards can follow without a seam.
 */
@Composable
fun Landscape(used: Float, modifier: Modifier = Modifier) {
    val p = Halte.palette
    val t by animateFloatAsState(
        used.coerceIn(0f, 1f), if (motionAllowed()) tween(1100) else snap(), label = "sun",
    )
    Canvas(modifier) {
        val sky = if (p.isDark) {
            listOf(lerp(Color(0xFF14465A), Color(0xFF1B2440), t), lerp(Color(0xFF2B6C7C), Color(0xFF7A4352), t))
        } else {
            listOf(lerp(Color(0xFF8FD3E8), Color(0xFFF7B58A), t), lerp(Color(0xFFD8F0F2), Color(0xFFFFE0A8), t))
        }
        drawRect(Brush.verticalGradient(sky))

        // From high on the right down to just behind the far hill.
        val sunAt = Offset(size.width * (0.80f - 0.06f * t), size.height * (0.24f + 0.34f * t))
        val r = size.height * 0.115f
        drawCircle(p.sun.copy(alpha = 0.25f), r * 1.55f, sunAt)
        drawCircle(lerp(p.sun, p.accent, t * 0.7f), r, sunAt)

        val far = if (p.isDark) Color(0xFF1F5563) else Color(0xFF6FB3BF)
        val mid = if (p.isDark) Color(0xFF17434F) else Color(0xFF2F8391)
        val near = if (p.isDark) Color(0xFF103340) else Color(0xFF0B5C73)
        hill(far, 0.60f, 0.46f, 0.66f, 0.52f)
        hill(mid, 0.74f, 0.66f, 0.54f, 0.70f)
        tree(Offset(size.width * 0.12f, size.height * 0.715f), size.height * 0.13f, near)
        tree(Offset(size.width * 0.19f, size.height * 0.71f), size.height * 0.09f, near)
        hill(near, 0.80f, 0.92f, 0.70f, 0.76f)
        path(if (p.isDark) Color(0xFF3B7482) else Color(0xFFBFE3EA))
        sign(Offset(size.width * 0.74f, size.height * 0.80f), size.height * 0.15f, p.accent, p.sun)

        val ground = Path().apply {
            moveTo(0f, size.height * 0.95f)
            quadraticTo(size.width * 0.5f, size.height * 0.89f, size.width, size.height * 0.95f)
            lineTo(size.width, size.height + 1); lineTo(0f, size.height + 1); close()
        }
        drawPath(ground, p.page)
    }
}

/** The same place seen from up close, for the pause: a soft sky, and hills under the buttons. Text stays readable on both. */
@Composable
fun Modifier.foothills(): Modifier {
    val p = Halte.palette
    val sky = if (p.isDark) Color(0xFF12313F) else Color(0xFFCDE9F1)
    val back = if (p.isDark) Color(0xFF173F4D) else Color(0xFFB4DAE2)
    val front = if (p.isDark) Color(0xFF1F5563) else Color(0xFF8CC6D0)
    return drawBehind {
        drawRect(Brush.verticalGradient(0f to sky, 0.7f to p.page))
        hill(back, 0.84f, 0.77f, 0.88f, 0.80f)
        hill(front, 0.88f, 0.93f, 0.82f, 0.89f)
    }
}

private fun DrawScope.hill(color: Color, left: Float, c1: Float, c2: Float, right: Float) {
    val w = size.width
    val h = size.height
    drawPath(Path().apply {
        moveTo(0f, h * left)
        cubicTo(w * 0.3f, h * c1, w * 0.62f, h * c2, w, h * right)
        lineTo(w, h); lineTo(0f, h); close()
    }, color)
}

private fun DrawScope.path(color: Color) {
    val w = size.width
    val h = size.height
    drawPath(Path().apply {
        moveTo(w * 0.40f, h)
        cubicTo(w * 0.72f, h * 0.93f, w * 0.44f, h * 0.87f, w * 0.64f, h * 0.795f)
    }, color, style = Stroke(h * 0.022f, cap = StrokeCap.Round))
}

private fun DrawScope.tree(foot: Offset, height: Float, color: Color) {
    drawLine(color, foot, foot - Offset(0f, height * 0.5f), height * 0.09f)
    drawOval(color, Offset(foot.x - height * 0.24f, foot.y - height), Size(height * 0.48f, height * 0.72f))
}

/** A stop sign-post: the "halte" on the way. */
private fun DrawScope.sign(foot: Offset, height: Float, board: Color, dot: Color) {
    drawLine(Color(0xFFE9F4F7), foot, foot - Offset(0f, height * 0.7f), height * 0.07f, StrokeCap.Round)
    val at = foot - Offset(0f, height * 0.78f)
    drawCircle(board, height * 0.27f, at)
    drawCircle(dot, height * 0.10f, at)
}
