package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Progress bar in the "Water" look (docs/design/water-ui.md): a rounded 6dp channel filled
 * with water, azure into aqua, a soft glow and a highlight along the top of the water, like
 * liquid in a glass tube. Pass [color] for a solid fill instead.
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
            ?: Brush.horizontalGradient(listOf(RzColors.Azure, RzColors.Cyan), startX = 0f, endX = filled.coerceAtLeast(h))
        val glow = (color ?: RzColors.Cyan).copy(alpha = 0.18f)
        val shine = Color.White.copy(alpha = 0.34f)
        val bloom = 2.dp.toPx()
        for (i in 0 until steps) {
            val x = i * (stepW + gap)
            drawRoundRect(RzColors.Track, Offset(x, 0f), Size(stepW, h), radius)
            val w = (filled - x).coerceIn(0f, stepW)
            if (w > 0f) {
                val fw = w.coerceAtLeast(h)
                // Soft glow: a slightly larger, faint copy behind the fill. Not on ladders: there it
                // would fill the gaps between steps and blur them into one bar.
                if (steps == 1) drawRoundRect(glow, Offset(x - bloom, -bloom), Size(fw + bloom * 2, h + bloom * 2), CornerRadius(h, h))
                drawRoundRect(fill, Offset(x, 0f), Size(fw, h), radius)
                // The water's surface catches the light: a thin highlight along the top.
                if (fw > h * 2f) drawRoundRect(shine, Offset(x + h / 2f, h * 0.16f), Size(fw - h, h * 0.26f), radius)
            }
        }
    }
}

/** "Strength ▬▬▬▬ 12": a stat on one line, its bar between the name and the number. */
/**
 * Where you are in a multi-step flow (onboarding, Awakening): a small-caps line over a
 * segmented bar, one segment per step.
 */
@Composable
fun StepProgress(label: String, step: Int, total: Int, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
            color = RzColors.TextMuted,
        )
        EnergyBar(step / total.toFloat(), segments = total)
    }
}

@Composable
fun StatRow(label: String, value: Int, fraction: Float, modifier: Modifier = Modifier) {
    // One line: name, bar, number. The name and number columns have fixed widths so the bars line up.
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.width(80.dp), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted, maxLines = 1)
        EnergyBar(fraction, Modifier.weight(1f))
        Text(value.toString(), Modifier.width(28.dp), style = MaterialTheme.typography.labelLarge, color = RzColors.TextPrimary, textAlign = TextAlign.End)
    }
}

/**
 * Round version of [EnergyBar] for a headline number, e.g. today's quest: a 6dp channel with
 * an azure-to-aqua arc that starts at the top, a soft glow and a bright bead of light at its
 * leading end. Pass [color] for a solid arc
 * (green once the quest is complete). [content] sits in the middle.
 */
@Composable
fun ProgressRing(
    fraction: Float,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    color: Color? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    // Same motion as the bar: fills from empty, then glides; read only in the draw phase.
    val target = fraction.coerceIn(0f, 1f)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    Box(
        modifier.size(size).semantics { progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = 6.dp.toPx()
            val bloom = 3.dp.toPx()
            // The track's outer edge is the ring's edge, so it lines up with text beside it; the glow may spill past.
            val inset = w / 2f
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(RzColors.Track, 0f, 360f, false, topLeft, arcSize, style = Stroke(w))
            val sweep = anim.value * 360f
            if (sweep <= 0f) return@Canvas
            val glow = (color ?: RzColors.Cyan).copy(alpha = 0.12f)
            // The gradient runs along the filled part (like the bar), so the arc always ends in cyan.
            val end = (sweep / 360f).coerceAtLeast(0.02f)
            val fill = color?.let { Brush.linearGradient(listOf(it, it)) }
                ?: Brush.sweepGradient(0f to RzColors.Azure, end to RzColors.Cyan, 1f to RzColors.Cyan)
            rotate(-90f) {
                drawArc(glow, 0f, sweep, false, topLeft, arcSize, style = Stroke(w + bloom * 2, cap = StrokeCap.Round))
                drawArc(fill, 0f, sweep, false, topLeft, arcSize, style = Stroke(w, cap = StrokeCap.Round))
                // A bead of light where the water has reached.
                val r = arcSize.width / 2f
                val a = sweep * (PI.toFloat() / 180f)
                drawCircle(Color.White.copy(alpha = 0.85f), radius = w * 0.24f, center = center + Offset(r * cos(a), r * sin(a)))
            }
        }
        content()
    }
}
