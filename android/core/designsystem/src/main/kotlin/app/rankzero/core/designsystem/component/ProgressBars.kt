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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Progress bar in the "Obsidian" look (docs/design/ui-direction.md): a thin 4dp track with a
 * crisp fill, deep blue into the accent, and no glow. Pass [color] for a solid fill instead.
 * Short ladders ([segments] 2..12, e.g. "stage 3 of 5") show small gaps between steps.
 * Used for XP, quest progress, stats and stages.
 *
 * Silent for screen readers: every bar sits beside text that says its value ("140 / 400 XP",
 * "Stage 2 of 7"), so a bar of its own would only add a bare percentage to listen to.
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
    val instant = reducedMotion()
    val anim = remember { Animatable(if (instant) target else 0f) }
    LaunchedEffect(target, instant) {
        if (instant) anim.snapTo(target) else anim.animateTo(target, tween(900, easing = FastOutSlowInEasing))
    }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(4.dp),
    ) {
        val h = size.height
        val radius = CornerRadius(h / 2f, h / 2f)
        val steps = if (segments in 2..12) segments else 1
        val gap = if (steps > 1) 3.dp.toPx() else 0f
        val stepW = (size.width - gap * (steps - 1)) / steps
        val filled = anim.value * size.width
        // The gradient runs across the filled part, so even a short bar ends in bright cyan.
        val fill = if (color == null) {
            Brush.horizontalGradient(listOf(RzColors.Azure, RzColors.Cyan), startX = 0f, endX = filled.coerceAtLeast(h))
        } else {
            null
        }
        for (i in 0 until steps) {
            val x = i * (stepW + gap)
            drawRoundRect(RzColors.Track, Offset(x, 0f), Size(stepW, h), radius)
            val w = (filled - x).coerceIn(0f, stepW)
            if (w > 0f) {
                val fw = w.coerceAtLeast(h)
                if (fill != null) drawRoundRect(fill, Offset(x, 0f), Size(fw, h), radius)
                else drawRoundRect(color!!, Offset(x, 0f), Size(fw, h), radius)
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

/** Widths of [StatRow]'s name and number columns, shared by a group of rows so their bars line up. */
@Immutable
data class StatColumns(val name: Dp = 80.dp, val value: Dp = 28.dp)

/**
 * Column widths for a group of [StatRow]s: as wide as the longest name and number at the phone's
 * text size, and never narrower than the usual 80dp and 28dp. Large text then never cuts a name
 * short or breaks a number over two lines, and the bars still line up.
 */
@Composable
fun rememberStatColumns(labels: List<String>, values: List<Int>): StatColumns {
    val measurer = rememberTextMeasurer()
    val nameStyle = MaterialTheme.typography.bodyMedium
    val valueStyle = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    return remember(labels, values, nameStyle, valueStyle, measurer, density) {
        fun widest(texts: List<String>, style: TextStyle) =
            texts.maxOfOrNull { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } ?: 0
        with(density) {
            StatColumns(
                name = maxOf(80.dp, widest(labels, nameStyle).toDp()),
                value = maxOf(28.dp, widest(values.map(Int::toString), valueStyle).toDp()),
            )
        }
    }
}

@Composable
fun StatRow(label: String, value: Int, fraction: Float, modifier: Modifier = Modifier, columns: StatColumns = StatColumns()) {
    // One line: name, bar, number. Rows of one group share [columns] so their bars line up.
    // A screen reader hears the row once: "Strength: 14".
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { text = AnnotatedString("$label: $value") },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, Modifier.width(columns.name), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted, maxLines = 1, softWrap = false)
        EnergyBar(fraction, Modifier.weight(1f))
        Text(
            value.toString(),
            Modifier.width(columns.value),
            style = MaterialTheme.typography.labelLarge,
            color = RzColors.TextPrimary,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Round version of [EnergyBar] for a headline number, e.g. today's quest: a thin 4dp track
 * with a crisp arc, deep blue into the accent, starting at the top. Pass [color] for a solid arc
 * (green once the quest is complete). [content] sits in the middle. Like the bar, the ring itself
 * is silent for screen readers; [content] says the number.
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
    val instant = reducedMotion()
    val anim = remember { Animatable(if (instant) target else 0f) }
    LaunchedEffect(target, instant) {
        if (instant) anim.snapTo(target) else anim.animateTo(target, tween(900, easing = FastOutSlowInEasing))
    }
    Box(
        modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val w = 4.dp.toPx()
            // The track's outer edge is the ring's edge, so it lines up with text beside it.
            val inset = w / 2f
            val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(RzColors.Track, 0f, 360f, false, topLeft, arcSize, style = Stroke(w))
            val sweep = anim.value * 360f
            if (sweep <= 0f) return@Canvas
            // The gradient runs along the filled part (like the bar), so the arc always ends in cyan.
            val end = (sweep / 360f).coerceAtLeast(0.02f)
            val stroke = Stroke(w, cap = StrokeCap.Round)
            rotate(-90f) {
                if (color != null) {
                    drawArc(color, 0f, sweep, false, topLeft, arcSize, style = stroke)
                } else {
                    val fill = Brush.sweepGradient(0f to RzColors.Azure, end to RzColors.Cyan, 1f to RzColors.Cyan)
                    drawArc(fill, 0f, sweep, false, topLeft, arcSize, style = stroke)
                }
            }
        }
        content()
    }
}
