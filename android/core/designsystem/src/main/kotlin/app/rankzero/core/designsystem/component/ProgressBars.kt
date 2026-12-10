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
 * Segmented energy bar (segments read as "charge", not a plain slider).
 * Used for XP and for stats.
 */
@Composable
fun EnergyBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    segments: Int = 20,
    colors: List<Color> = listOf(RzColors.Cyan, RzColors.Violet),
) {
    // Charges up from empty when it first appears, then glides to each new value.
    // Read only in the draw phase below, so the animation never recomposes.
    val target = fraction.coerceIn(0f, 1f)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(target, tween(900, easing = FastOutSlowInEasing)) }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(10.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f) },
    ) {
        val gap = 2.dp.toPx()
        val segW = (size.width - gap * (segments - 1)) / segments
        val lit = anim.value * segments
        val brush = Brush.horizontalGradient(colors, startX = 0f, endX = size.width)
        for (i in 0 until segments) {
            val x = i * (segW + gap)
            val fill = (lit - i).coerceIn(0f, 1f)
            drawRect(RzColors.Line.copy(alpha = 0.6f), Offset(x, 0f), Size(segW, size.height))
            if (fill > 0f) drawRect(brush, Offset(x, 0f), Size(segW * fill, size.height))
        }
    }
}

/** "STR  12" row with a bar. */
@Composable
fun StatRow(label: String, value: Int, fraction: Float, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
            Text(value.toString(), style = MaterialTheme.typography.labelLarge, color = RzColors.TextPrimary)
        }
        EnergyBar(fraction, segments = 12)
    }
}
