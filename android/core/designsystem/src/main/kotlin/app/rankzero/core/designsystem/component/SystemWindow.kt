package app.rankzero.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Rank Zero's panel in the "Water" look (Evren, 2026-12-13; docs/design/water-ui.md): a layer of
 * clear glass over the deep water, with generously rounded corners and a rim lit from above.
 * No coloured outline and no glow. [emphasis] lets the one panel that matters most on a screen
 * (the next exercise, the equipped title) catch more light, with the screen's single soft shadow.
 */
val SystemWindowShape: Shape = RoundedCornerShape(24.dp)

private val EmphasisShadow = Shadow(radius = 28.dp, color = RzColors.Cyan, alpha = 0.12f)

/**
 * @param code small readout on the right of the label (e.g. a date or "LV 3").
 * @param materialize let the window rise into place when it appears.
 * @param solid give the glass a deep-water base, for a window floating over other content
 *   (notices), so nothing shows through behind its text.
 */
@Composable
fun SystemWindow(
    modifier: Modifier = Modifier,
    label: String? = null,
    code: String? = null,
    emphasis: Boolean = false,
    materialize: Boolean = true,
    solid: Boolean = false,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .materialize(materialize)
            .then(if (emphasis) Modifier.dropShadow(SystemWindowShape, EmphasisShadow) else Modifier)
            .then(if (solid) Modifier.background(RzColors.Abyss, SystemWindowShape) else Modifier)
            .glass(SystemWindowShape, emphasis)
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

/** Small spaced-caps header with a tiny bubble in front, e.g. "◦ NEXT UP". */
@Composable
fun SystemLabel(text: String, modifier: Modifier = Modifier, color: Color = RzColors.SoftCyan) {
    val dot = if (color == RzColors.SoftCyan) RzColors.Cyan else color
    Row(modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        // The bubble's soft light reaches 3dp past it, so it sits 3dp in: the light's edge lines up with the text below.
        Canvas(Modifier.padding(start = 3.dp, end = 9.dp).size(6.dp)) {
            val r = size.minDimension / 2f
            drawCircle(dot.copy(alpha = 0.18f), radius = r * 1.7f) // soft light around it
            drawCircle(dot.copy(alpha = 0.35f), radius = r)
            drawCircle(dot, radius = r - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            drawCircle(Color.White.copy(alpha = 0.9f), radius = r * 0.34f, center = center + Offset(-r * 0.32f, -r * 0.32f))
        }
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
            color = color,
        )
    }
}
