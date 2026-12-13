package app.rankzero.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Rank Zero's panel in the "Obsidian" look (Evren, 2026-12-13; docs/design/ui-direction.md): a
 * matte, nearly opaque surface with 16dp corners and a crisp 1dp edge that catches a little light
 * along the top. [emphasis] lights the edge in the accent and adds a soft glow, for the one panel
 * that matters most on a screen (the next exercise, the equipped title).
 */
val SystemWindowShape: Shape = RoundedCornerShape(16.dp)

/**
 * @param code small readout on the right of the label (e.g. a date or "LV 3").
 * @param materialize let the window ease into place when it appears.
 * @param solid make the surface fully opaque, for a window floating over other content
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
            .then(if (solid) Modifier.background(RzColors.Panel, SystemWindowShape) else Modifier)
            .panel(SystemWindowShape, emphasis)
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

/** Small spaced-caps header with a precise accent marker in front, e.g. "▪ NEXT UP". */
@Composable
fun SystemLabel(text: String, modifier: Modifier = Modifier, color: Color = RzColors.SoftCyan) {
    val mark = if (color == RzColors.SoftCyan) RzColors.Cyan else color
    Row(modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        // A 4dp square centred 6dp in, text 18dp in: the same geometry as SystemStatus, so the two line up when stacked.
        Box(Modifier.padding(start = 4.dp, end = 10.dp).size(4.dp).background(mark, RoundedCornerShape(1.dp)))
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.6.sp),
            color = color,
        )
    }
}
