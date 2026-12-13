package app.rankzero.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A built-in avatar, drawn from its definition (shared/game-config/avatars.json). Original sigil art. */
data class AvatarSpec(val id: String, val shape: String, val palette: List<String>, val glyph: String)

private fun hex(c: String): Color = Color(android.graphics.Color.parseColor(c))

@Composable
fun AvatarSigil(
    spec: AvatarSpec,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    selected: Boolean = false,
    // Decorative by default: a name always sits beside it. The picker passes what the sigil shows.
    contentDescription: String? = null,
) {
    val colors = spec.palette.map(::hex).ifEmpty { listOf(RzColors.Cyan, RzColors.Azure) }
    Canvas(modifier.size(size).then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)) {
        val s = this.size.minDimension
        val outline = shapePath(spec.shape, s)
        drawPath(outline, Brush.linearGradient(colors.map { it.copy(alpha = 0.22f) }, Offset.Zero, Offset(s, s)))
        drawPath(outline, Brush.linearGradient(colors, Offset.Zero, Offset(s, s)), style = Stroke(width = s * if (selected) 0.07f else 0.04f))
        drawGlyph(spec.glyph, s, colors.first(), colors.last())
    }
}

private fun shapePath(shape: String, s: Float): Path = Path().apply {
    val c = s / 2f
    val r = s * 0.46f
    when (shape) {
        "hexagon" -> {
            for (i in 0 until 6) {
                val a = PI / 3 * i - PI / 2
                val p = Offset(c + r * cos(a).toFloat(), c + r * sin(a).toFloat())
                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
        "diamond" -> { moveTo(c, c - r); lineTo(c + r, c); lineTo(c, c + r); lineTo(c - r, c); close() }
        "shield" -> {
            moveTo(c - r * 0.85f, c - r * 0.8f); lineTo(c + r * 0.85f, c - r * 0.8f); lineTo(c + r * 0.85f, c)
            quadraticTo(c + r * 0.7f, c + r * 0.7f, c, c + r); quadraticTo(c - r * 0.7f, c + r * 0.7f, c - r * 0.85f, c); close()
        }
        else -> addOval(Rect(c - r, c - r, c + r, c + r))
    }
}

private fun DrawScope.drawGlyph(glyph: String, s: Float, a: Color, b: Color) {
    val c = s / 2f
    val r = s * 0.2f
    val stroke = Stroke(width = s * 0.06f, cap = StrokeCap.Round)
    val brush = Brush.linearGradient(listOf(a, b), Offset(c - r, c - r), Offset(c + r, c + r))
    fun poly(vararg pts: Pair<Float, Float>, closed: Boolean = false) = Path().apply {
        pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(c + x * r, c + y * r) else lineTo(c + x * r, c + y * r) }
        if (closed) close()
    }
    when (glyph) {
        "zero" -> { drawArc(brush, 20f, 300f, false, Offset(c - r, c - r), Size(2 * r, 2 * r), style = stroke); drawLine(brush, Offset(c - r * 0.6f, c + r * 0.7f), Offset(c + r * 0.6f, c - r * 0.7f), stroke.width, StrokeCap.Round) }
        "spark" -> drawPath(poly(0f to -1.2f, 0.25f to -0.25f, 1.2f to 0f, 0.25f to 0.25f, 0f to 1.2f, -0.25f to 0.25f, -1.2f to 0f, -0.25f to -0.25f, closed = true), brush)
        "wave" -> drawPath(Path().apply { moveTo(c - r * 1.2f, c); for (i in 1..24) { val x = -1.2f + i * 0.1f; lineTo(c + x * r, c + sin(x * 2.6f) * r * 0.6f) } }, brush, style = stroke)
        "peak" -> drawPath(poly(-1.1f to 0.8f, 0f to -0.9f, 1.1f to 0.8f), brush, style = stroke)
        "flame" -> drawPath(Path().apply { moveTo(c, c - r * 1.2f); cubicTo(c + r * 1.2f, c - r * 0.2f, c + r * 0.8f, c + r * 1.1f, c, c + r * 1.1f); cubicTo(c - r * 0.8f, c + r * 1.1f, c - r * 1.2f, c - r * 0.2f, c, c - r * 1.2f) }, brush, style = stroke)
        "bolt" -> drawPath(poly(0.3f to -1.2f, -0.6f to 0.1f, 0.1f to 0.1f, -0.3f to 1.2f, 0.6f to -0.1f, -0.1f to -0.1f, closed = true), brush)
        "moon" -> drawArc(brush, 60f, 240f, false, Offset(c - r, c - r), Size(2 * r, 2 * r), style = stroke)
        "leaf" -> { drawPath(Path().apply { moveTo(c - r, c + r); quadraticTo(c - r, c - r, c + r, c - r); quadraticTo(c + r, c + r, c - r, c + r) }, brush, style = stroke); drawLine(brush, Offset(c - r, c + r), Offset(c + r * 0.4f, c - r * 0.4f), stroke.width * 0.7f, StrokeCap.Round) }
        "star" -> drawPath(Path().apply { for (i in 0 until 10) { val rr = if (i % 2 == 0) r * 1.2f else r * 0.5f; val ang = PI / 5 * i - PI / 2; val x = c + rr * cos(ang).toFloat(); val y = c + rr * sin(ang).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }, brush)
        "sun" -> { drawCircle(brush, r * 0.55f, Offset(c, c)); for (i in 0 until 8) { val ang = PI / 4 * i; drawLine(brush, Offset(c + r * 0.85f * cos(ang).toFloat(), c + r * 0.85f * sin(ang).toFloat()), Offset(c + r * 1.25f * cos(ang).toFloat(), c + r * 1.25f * sin(ang).toFloat()), stroke.width * 0.7f, StrokeCap.Round) } }
        "orbit" -> { drawOval(brush, Offset(c - r * 1.2f, c - r * 0.5f), Size(r * 2.4f, r), style = stroke); drawCircle(brush, r * 0.35f, Offset(c, c)) }
        "mountain" -> drawPath(poly(-1.2f to 0.8f, -0.4f to -0.4f, 0f to 0.2f, 0.5f to -0.9f, 1.2f to 0.8f), brush, style = stroke)
        else -> drawCircle(brush, r, Offset(c, c), style = stroke)
    }
}
