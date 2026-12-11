package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

/** Fully rounded ends: the "Hairline" look's button shape. */
private val PillShape = RoundedCornerShape(percent = 50)

/**
 * Primary call-to-action: a light pill with dark text (Hairline look). Minimum 52dp tall.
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
    PillButton(text, onClick, modifier, enabled, loading, primary = true)
}

/** Secondary action: an outline pill with a hairline border (e.g. "Daily check-in"). */
@Composable
fun LineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PillButton(text, onClick, modifier, enabled, loading = false, primary = false)
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, loading: Boolean, primary: Boolean) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(durationMillis = 90), label = "press")
    val clickable = enabled && !loading
    val haptics = rememberSystemHaptics()
    val fg = if (primary) RzColors.Abyss else RzColors.TextPrimary
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = if (primary) 52.dp else 44.dp, minWidth = if (primary) 160.dp else 0.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled || loading) 1f else 0.4f
            }
            .then(if (primary) Modifier.background(RzColors.TextPrimary, PillShape) else Modifier.border(1.dp, RzColors.Hairline, PillShape))
            .clip(PillShape)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, enabled = clickable, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = if (primary) 24.dp else 20.dp, vertical = if (primary) 14.dp else 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = fg, strokeWidth = 2.dp)
            Text(text, style = if (primary) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium, color = fg)
        }
    }
}
