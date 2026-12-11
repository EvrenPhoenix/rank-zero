package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Progress bar in the "Halo" look: a rounded 6dp track with a violet-to-cyan fill and a soft
 * glow, like the S monogram's gradient. Pass [color] for a solid fill instead.
 * Short ladders ([segments] 2..12, e.g. "stage 3 of 5") show small gaps between steps.
 * Used for XP, quest progress, stats and stages.
 */
@Composable
fun EnergyBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    segments: Int = 0,
    color: Color? = null,
) {
    // Fills from empty when it first appears, then glides to each new value.
    // Read only in the draw phase below, so the animation never recomposes.
    val target = fraction.coerceIn(0f, 1f)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f) },
    ) {
        val h = size.height
        val radius = CornerRadius(h / 2f, h / 2f)
        val steps = if (segments in 2..12) segments else 1
        val gap = if (steps > 1) 3.dp.toPx() else 0f
        val stepW = (size.width - gap * (steps - 1)) / steps
        val filled = anim.value * size.width
        // The gradient runs across the filled part, so even a short bar ends in bright cyan.
        val fill = color?.let { Brush.linearGradient(listOf(it, it)) }
            ?: Brush.horizontalGradient(listOf(RzColors.Violet, RzColors.Cyan), startX = 0f, endX = filled.coerceAtLeast(h))
        val glow = (color ?: RzColors.Cyan).copy(alpha = 0.22f)
        val bloom = 2.dp.toPx()
        for (i in 0 until steps) {
            val x = i * (stepW + gap)
            drawRoundRect(RzColors.Track, Offset(x, 0f), Size(stepW, h), radius)
            val w = (filled - x).coerceIn(0f, stepW)
            if (w > 0f) {
                val fw = w.coerceAtLeast(h)
                // Soft glow: a slightly larger, faint copy behind the fill.
                drawRoundRect(glow, Offset(x - bloom, -bloom), Size(fw + bloom * 2, h + bloom * 2), CornerRadius(h, h))
                drawRoundRect(fill, Offset(x, 0f), Size(fw, h), radius)
            }
        }
    }
}

/** "Strength  12" row with a bar. */
@Composable
fun StatRow(label: String, value: Int, fraction: Float, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
            Text(value.toString(), style = MaterialTheme.typography.labelLarge, color = RzColors.TextPrimary)
        }
        EnergyBar(fraction)
    }
}
