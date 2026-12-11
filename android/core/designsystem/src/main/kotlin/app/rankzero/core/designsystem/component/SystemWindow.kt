package app.rankzero.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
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
 * Rank Zero's panel in the "Hairline" look Evren chose on 2026-12-11 (docs/brand/ui-concepts):
 * a flat dark card with softly rounded corners and a single 1dp hairline. No cut corners,
 * no glow. [emphasis] lights the hairline cyan for the one panel that matters most on a
 * screen (the next exercise, the equipped title).
 */
val SystemWindowShape: Shape = RoundedCornerShape(16.dp)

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
            .background(RzColors.Panel, SystemWindowShape)
            .border(1.dp, if (emphasis) RzColors.Cyan.copy(alpha = 0.55f) else RzColors.Hairline, SystemWindowShape)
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

/** Small, widely spaced caps header, e.g. "NEXT UP". */
@Composable
fun SystemLabel(text: String, modifier: Modifier = Modifier, color: Color = RzColors.TextMuted) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
        color = color,
        modifier = modifier.semantics { heading() },
    )
}
