package app.rankzero.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Rank Zero's panel in the "Halo" look Evren chose on 2026-12-11 (docs/brand/ui-concepts),
 * the same language as the S monogram: generously rounded corners, a deep gradient fill,
 * a fine cyan-to-violet edge and a soft glow around it. No cut corners.
 * [emphasis] brightens the edge and glow for the one panel that matters most on a screen
 * (the next exercise, the equipped title).
 */
val SystemWindowShape: Shape = RoundedCornerShape(22.dp)

/** The fine glowing edge: bright cyan at the top left, fading out, then violet at the bottom right. */
private fun haloEdge(emphasis: Boolean): Brush {
    val boost = if (emphasis) 1.6f else 1f
    return Brush.linearGradient(
        0f to RzColors.Cyan.copy(alpha = (0.53f * boost).coerceAtMost(1f)),
        0.4f to RzColors.Violet.copy(alpha = (0.27f * boost).coerceAtMost(1f)),
        0.7f to RzColors.Line.copy(alpha = if (emphasis) 0.6f else 0.35f),
        1f to RzColors.Violet.copy(alpha = (0.4f * boost).coerceAtMost(1f)),
    )
}

private val PanelFill = Brush.verticalGradient(listOf(RzColors.PanelTop, RzColors.PanelBottom))

/**
 * @param code small readout on the right of the label (e.g. a date or "LV 3").
 * @param materialize reveal the window with a scan line when it appears.
 */
@Composable
fun SystemWindow(
    modifier: Modifier = Modifier,
    label: String? = null,
    code: String? = null,
    emphasis: Boolean = false,
    materialize: Boolean = true,
    contentPadding: Dp = 20.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .materialize(materialize)
            .dropShadow(SystemWindowShape, Shadow(radius = 24.dp, color = RzColors.Cyan, alpha = if (emphasis) 0.16f else 0.07f))
            .background(PanelFill, SystemWindowShape)
            .border(1.dp, haloEdge(emphasis), SystemWindowShape)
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

/** Small spaced-caps header with a glowing dot in front, e.g. "• NEXT UP". */
@Composable
fun SystemLabel(text: String, modifier: Modifier = Modifier, color: Color = RzColors.SoftCyan) {
    val dot = if (color == RzColors.SoftCyan) RzColors.Cyan else color
    Row(modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        // The glow reaches 3dp past the dot, so the dot sits 3dp in: the glow's edge lines up with the text below.
        Canvas(Modifier.padding(start = 3.dp, end = 9.dp).size(6.dp)) {
            drawCircle(dot.copy(alpha = 0.35f), radius = size.minDimension) // soft glow
            drawCircle(dot)
        }
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
            color = color,
        )
    }
}
