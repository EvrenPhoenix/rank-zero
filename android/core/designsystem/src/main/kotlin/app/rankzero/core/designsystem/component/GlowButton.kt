package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

private val ButtonShape = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp)

/**
 * Primary call-to-action. Minimum 48dp touch target.
 *
 * Feedback is instant: the button presses in and ripples the moment a finger
 * lands. Pass [loading] while waiting for the server: the button keeps its
 * look, shows a spinner and ignores further taps (no double submits).
 */
@Composable
fun GlowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(durationMillis = 90), label = "press")
    val clickable = enabled && !loading
    val haptics = rememberSystemHaptics()
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp, minWidth = 160.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled || loading) 1f else 0.4f
            }
            .energyEdge(ButtonShape, animated = clickable)
            .background(
                Brush.horizontalGradient(listOf(RzColors.Cyan.copy(alpha = 0.16f), RzColors.Violet.copy(alpha = 0.22f))),
                ButtonShape,
            )
            .clip(ButtonShape)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, enabled = clickable, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = RzColors.Cyan, strokeWidth = 2.dp)
            Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = RzColors.TextPrimary)
        }
    }
}
