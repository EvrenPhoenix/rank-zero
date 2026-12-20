package app.rankzero.core.designsystem.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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

private fun parseHexOrNull(c: String): Color? = runCatching { Color(android.graphics.Color.parseColor(c)) }.getOrNull()

@Composable
fun AvatarSigil(
    spec: AvatarSpec,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    selected: Boolean = false,
    // Decorative by default: a name always sits beside it. The picker passes what the sigil shows.
    contentDescription: String? = null,
) {
    val colors = remember(spec.palette) {
        spec.palette.mapNotNull(::parseHexOrNull).ifEmpty { listOf(RzColors.Cyan, RzColors.Azure) }
    }
    Spacer(
        modifier
            .size(size)
            .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)
            .drawWithCache {
                val s = this.size.minDimension
                val outline = shapePath(spec.shape, s)
                val fillBrush = Brush.linearGradient(colors.map { it.copy(alpha = 0.22f) }, Offset.Zero, Offset(s, s))
                val edgeBrush = Brush.linearGradient(colors, Offset.Zero, Offset(s, s))
                val edgeStroke = Stroke(width = s * if (selected) 0.07f else 0.04f)
                val c = s / 2f
                val r = s * 0.2f
                val glyphStroke = Stroke(width = s * 0.06f, cap = StrokeCap.Round)
                val glyphBrush = Brush.linearGradient(listOf(colors.first(), colors.last()), Offset(c - r, c - r), Offset(c + r, c + r))
                val glyphPath = glyphPathFor(spec.glyph, c, r)
                onDrawBehind {
                    drawPath(outline, fillBrush)
                    drawPath(outline, edgeBrush, style = edgeStroke)
                    drawGlyph(spec.glyph, glyphPath, c, r, glyphBrush, glyphStroke)
                }
            },
    )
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

private fun glyphPathFor(glyph: String, c: Float, r: Float): Path? {
    fun poly(vararg pts: Pair<Float, Float>, closed: Boolean = false) = Path().apply {
        pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(c + x * r, c + y * r) else lineTo(c + x * r, c + y * r) }
        if (closed) close()
    }
    return when (glyph) {
        "spark" -> poly(0f to -1.2f, 0.25f to -0.25f, 1.2f to 0f, 0.25f to 0.25f, 0f to 1.2f, -0.25f to 0.25f, -1.2f to 0f, -0.25f to -0.25f, closed = true)
        "wave" -> Path().apply { moveTo(c - r * 1.2f, c); for (i in 1..24) { val x = -1.2f + i * 0.1f; lineTo(c + x * r, c + sin(x * 2.6f) * r * 0.6f) } }
        "peak" -> poly(-1.1f to 0.8f, 0f to -0.9f, 1.1f to 0.8f)
        "flame" -> Path().apply { moveTo(c, c - r * 1.2f); cubicTo(c + r * 1.2f, c - r * 0.2f, c + r * 0.8f, c + r * 1.1f, c, c + r * 1.1f); cubicTo(c - r * 0.8f, c + r * 1.1f, c - r * 1.2f, c - r * 0.2f, c, c - r * 1.2f) }
        "bolt" -> poly(0.3f to -1.2f, -0.6f to 0.1f, 0.1f to 0.1f, -0.3f to 1.2f, 0.6f to -0.1f, -0.1f to -0.1f, closed = true)
        "leaf" -> Path().apply { moveTo(c - r, c + r); quadraticTo(c - r, c - r, c + r, c - r); quadraticTo(c + r, c + r, c - r, c + r) }
        "star" -> Path().apply { for (i in 0 until 10) { val rr = if (i % 2 == 0) r * 1.2f else r * 0.5f; val ang = PI / 5 * i - PI / 2; val x = c + rr * cos(ang).toFloat(); val y = c + rr * sin(ang).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }; close() }
        "mountain" -> poly(-1.2f to 0.8f, -0.4f to -0.4f, 0f to 0.2f, 0.5f to -0.9f, 1.2f to 0.8f)
        else -> null
    }
}

private fun DrawScope.drawGlyph(glyph: String, cachedPath: Path?, c: Float, r: Float, brush: Brush, stroke: Stroke) {
    when (glyph) {
        "zero" -> { drawArc(brush, 20f, 300f, false, Offset(c - r, c - r), Size(2 * r, 2 * r), style = stroke); drawLine(brush, Offset(c - r * 0.6f, c + r * 0.7f), Offset(c + r * 0.6f, c - r * 0.7f), stroke.width, StrokeCap.Round) }
        "spark", "bolt", "star" -> cachedPath?.let { drawPath(it, brush) }
        "wave", "peak", "flame", "mountain" -> cachedPath?.let { drawPath(it, brush, style = stroke) }
        "moon" -> drawArc(brush, 60f, 240f, false, Offset(c - r, c - r), Size(2 * r, 2 * r), style = stroke)
        "leaf" -> { cachedPath?.let { drawPath(it, brush, style = stroke) }; drawLine(brush, Offset(c - r, c + r), Offset(c + r * 0.4f, c - r * 0.4f), stroke.width * 0.7f, StrokeCap.Round) }
        "sun" -> { drawCircle(brush, r * 0.55f, Offset(c, c)); for (i in 0 until 8) { val ang = PI / 4 * i; drawLine(brush, Offset(c + r * 0.85f * cos(ang).toFloat(), c + r * 0.85f * sin(ang).toFloat()), Offset(c + r * 1.25f * cos(ang).toFloat(), c + r * 1.25f * sin(ang).toFloat()), stroke.width * 0.7f, StrokeCap.Round) } }
        "orbit" -> { drawOval(brush, Offset(c - r * 1.2f, c - r * 0.5f), Size(r * 2.4f, r), style = stroke); drawCircle(brush, r * 0.35f, Offset(c, c)) }
        else -> drawCircle(brush, r, Offset(c, c), style = stroke)
    }
}
