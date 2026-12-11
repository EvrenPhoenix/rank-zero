package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors

enum class Rank(val color: Color) {
    E(RzColors.RankE), D(RzColors.RankD), C(RzColors.RankC), B(RzColors.RankB), A(RzColors.RankA), S(RzColors.RankS),
}

/**
 * Rank badge in the "Halo" look, like the S monogram's ring: a soft glow in the rank's colour,
 * a faint ring, a bright arc for [progress] (e.g. XP into the level) and a clean letter.
 * The arc sweeps in when the badge appears; it is drawn in the draw phase only.
 */
@Composable
fun RankBadge(
    rank: Rank,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    progress: Float = 1f,
    contentDescription: String = "Rank ${rank.name}",
) {
    val target = progress.coerceIn(0f, 1f)
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(target) { sweep.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    Box(
        modifier
            .size(size)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val unit = this.size.minDimension / 56f // the mockup's 56-unit grid
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            val r = 24f * unit
            drawCircle(Brush.radialGradient(listOf(rank.color.copy(alpha = 0.22f), Color.Transparent), c, 27f * unit), 27f * unit, c)
            drawCircle(RzColors.Panel, r, c)
            drawCircle(rank.color.copy(alpha = 0.25f), r, c, style = Stroke(width = 1.2f * unit))
            if (sweep.value > 0f) {
                drawArc(
                    color = rank.color,
                    startAngle = -90f,
                    sweepAngle = 360f * sweep.value,
                    useCenter = false,
                    topLeft = Offset(c.x - r, c.y - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(width = 2.2f * unit, cap = StrokeCap.Round),
                )
            }
        }
        Text(
            rank.name,
            color = rank.color,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size.value * 21f / 56f).sp,
        )
    }
}
