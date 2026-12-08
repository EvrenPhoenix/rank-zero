package app.rankzero.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

private val ButtonShape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)

/** Primary call-to-action. Minimum 48dp touch target. */
@Composable
fun GlowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp, minWidth = 160.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .energyEdge(ButtonShape, animated = enabled)
            .background(
                Brush.horizontalGradient(listOf(RzColors.Cyan.copy(alpha = 0.16f), RzColors.Violet.copy(alpha = 0.22f))),
                ButtonShape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = RzColors.TextPrimary)
    }
}
