package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Rank Zero's signature panel: an angular plate with two diagonally cut
 * corners and a cyan -> violet "energy" edge that slowly flows around it.
 * (Deliberately angular and label-led, not a rounded translucent box.)
 */
val SystemWindowShape: Shape = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp)

/**
 * @param code small readout on the right of the label (e.g. a date or "LV 3").
 * @param materialize reveal the window with a scan line when it appears.
 */
@Composable
fun SystemWindow(
    modifier: Modifier = Modifier,
    label: String? = null,
    code: String? = null,
    animatedEdge: Boolean = true,
    materialize: Boolean = true,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .materialize(materialize)
            .energyEdge(SystemWindowShape, animated = animatedEdge)
            .background(
                Brush.verticalGradient(listOf(RzColors.PanelHigh.copy(alpha = 0.94f), RzColors.Panel.copy(alpha = 0.92f))),
                SystemWindowShape,
            )
            .cornerTicks()
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (label != null || code != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (label != null) SystemLabel(label, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                if (code != null) {
                    Text(code.uppercase(), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
                }
            }
        }
        content()
    }
}

/** Bracket ticks on the two square corners (top-right, bottom-left): a HUD frame. */
private fun Modifier.cornerTicks(): Modifier = drawWithContent {
    drawContent()
    val len = 10.dp.toPx()
    val inset = 5.dp.toPx()
    val w = 1.5.dp.toPx()
    val c = RzColors.Cyan.copy(alpha = 0.7f)
    // top-right
    drawLine(c, Offset(size.width - inset - len, inset), Offset(size.width - inset, inset), w)
    drawLine(c, Offset(size.width - inset, inset), Offset(size.width - inset, inset + len), w)
    // bottom-left
    drawLine(c, Offset(inset, size.height - inset - len), Offset(inset, size.height - inset), w)
    drawLine(c, Offset(inset, size.height - inset), Offset(inset + len, size.height - inset), w)
}

/** Small monospace header with a diamond marker, e.g. "◆ DAILY QUEST". */
@Composable
fun SystemLabel(text: String, modifier: Modifier = Modifier, color: Color = RzColors.Cyan) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(7.dp)
                .graphicsLayer { rotationZ = 45f }
                .background(color),
        )
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier
                .padding(start = 10.dp)
                .semantics { heading() },
        )
    }
}

/** Draws a glowing gradient border that flows along the shape. */
@Composable
fun Modifier.energyEdge(shape: Shape, animated: Boolean = true, width: Dp = 1.5.dp): Modifier =
    if (animated) animatedEnergyEdge(shape, width) else staticEnergyEdge(shape, width) { 0f }

@Composable
private fun Modifier.animatedEnergyEdge(shape: Shape, width: Dp): Modifier {
    // Keep the State and read it only while drawing: the flowing edge then just
    // redraws each frame instead of recomposing the button/panel (and its content).
    val phase = rememberInfiniteTransition(label = "energyEdge").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 4200, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    return staticEnergyEdge(shape, width) { phase.value }
}

private fun Modifier.staticEnergyEdge(shape: Shape, width: Dp, phase: () -> Float): Modifier = drawWithContent {
    drawContent()
    val span = size.width + size.height
    val shift = span * phase()
    val brush = Brush.linearGradient(
        colors = listOf(RzColors.Cyan, RzColors.Violet, RzColors.Magenta.copy(alpha = 0.6f), RzColors.Cyan),
        start = Offset(-span + shift, 0f),
        end = Offset(shift, size.height),
        tileMode = TileMode.Repeated,
    )
    val outline = shape.createOutline(size, layoutDirection, this)
    // Soft outer glow, then the crisp edge on top.
    drawOutline(outline, brush, alpha = 0.18f, style = Stroke(width = width.toPx() * 5))
    drawOutline(outline, brush, style = Stroke(width = width.toPx()))
}
