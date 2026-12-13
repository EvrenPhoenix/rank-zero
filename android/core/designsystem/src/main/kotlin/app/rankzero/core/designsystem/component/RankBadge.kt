package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shadow as TextShadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.R
import app.rankzero.core.designsystem.theme.RzColors

enum class Rank(val color: Color) {
    F(RzColors.RankF), E(RzColors.RankE), D(RzColors.RankD), C(RzColors.RankC), B(RzColors.RankB), A(RzColors.RankA), S(RzColors.RankS),
}

/** Corner radius of the tile, as a share of its side (16 on a 52 tile, like the panels' soft corners). */
private const val CORNER = 0.3f

/**
 * Rank badge as a tile (Evren's pick 2026-12-12, replacing the round badge), in the "Obsidian" look:
 * a rounded square of matte surface tinted by the rank, a faint edge in the rank's colour that
 * fills clockwise from the top with [progress] (e.g. XP into the level), a soft glow and a glowing letter.
 * The edge sweeps in when the badge appears; it is drawn in the draw phase only.
 */
@Composable
fun RankBadge(
    rank: Rank,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    progress: Float = 1f,
    // Read once as "Rank E". Pass null where text beside the badge already names the rank.
    contentDescription: String? = "${stringResource(R.string.term_rank)} ${rank.name}",
) {
    val target = progress.coerceIn(0f, 1f)
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(target) { sweep.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    Box(
        modifier
            .size(size)
            .dropShadow(RoundedCornerShape(size * CORNER), Shadow(radius = size * 0.3f, color = rank.color, alpha = 0.16f))
            .clearAndSetSemantics { contentDescription?.let { this.contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val edge = this.size.minDimension * 0.04f
            val inset = edge / 2f
            val rect = Rect(Offset(inset, inset), Size(this.size.width - edge, this.size.height - edge))
            val radius = this.size.minDimension * CORNER - inset
            drawRoundRect(
                Brush.verticalGradient(listOf(RzColors.PanelHigh, RzColors.Abyss)),
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = CornerRadius(radius),
            )
            drawRoundRect(
                Brush.verticalGradient(listOf(rank.color.copy(alpha = 0.16f), rank.color.copy(alpha = 0.03f))),
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = CornerRadius(radius),
            )
            val outline = tileOutline(rect, radius)
            drawPath(outline, rank.color.copy(alpha = 0.3f), style = Stroke(width = edge))
            if (sweep.value > 0f) {
                val measure = PathMeasure().apply { setPath(outline, false) }
                val part = Path()
                measure.getSegment(0f, measure.length * sweep.value, part, true)
                drawPath(part, rank.color, style = Stroke(width = edge, cap = StrokeCap.Round))
            }
        }
        Text(
            rank.name,
            style = TextStyle(
                color = rank.color,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 22f / 52f).sp,
                shadow = TextShadow(rank.color.copy(alpha = 0.55f), blurRadius = size.value * 0.25f),
            ),
        )
    }
}

/** The tile's outline as one path that starts at the top centre and runs clockwise, so a segment of it is the XP edge. */
private fun tileOutline(r: Rect, radius: Float): Path = Path().apply {
    val d = radius * 2
    moveTo(r.center.x, r.top)
    lineTo(r.right - radius, r.top)
    arcTo(Rect(r.right - d, r.top, r.right, r.top + d), -90f, 90f, false)
    lineTo(r.right, r.bottom - radius)
    arcTo(Rect(r.right - d, r.bottom - d, r.right, r.bottom), 0f, 90f, false)
    lineTo(r.left + radius, r.bottom)
    arcTo(Rect(r.left, r.bottom - d, r.left + d, r.bottom), 90f, 90f, false)
    lineTo(r.left, r.top + radius)
    arcTo(Rect(r.left, r.top, r.left + d, r.top + d), 180f, 90f, false)
    close()
}
