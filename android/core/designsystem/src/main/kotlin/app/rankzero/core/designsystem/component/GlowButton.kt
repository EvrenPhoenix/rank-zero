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
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

/** Fully rounded ends, like the ring of the S monogram. */
private val PillShape = RoundedCornerShape(percent = 50)

private val PrimaryFill = Brush.horizontalGradient(listOf(RzColors.ButtonStart, RzColors.ButtonEnd))
private val PrimaryEdge = Brush.horizontalGradient(listOf(RzColors.Cyan, RzColors.Violet))

/**
 * Primary call-to-action in the "Halo" look: a cyan-to-violet gradient pill with a soft glow
 * and white text. Minimum 52dp tall.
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

/** Secondary action: an outline pill with a faint cyan edge (e.g. "Daily check-in", "Back"). */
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
    val fg = if (primary) Color.White else RzColors.SoftCyan
    val look = if (primary) {
        Modifier
            .dropShadow(PillShape, Shadow(radius = 22.dp, color = RzColors.Cyan, offset = DpOffset(0.dp, 6.dp), alpha = if (enabled) 0.2f else 0f))
            .background(PrimaryFill, PillShape)
            .border(1.dp, PrimaryEdge, PillShape)
    } else {
        Modifier.border(1.dp, RzColors.Cyan.copy(alpha = 0.25f), PillShape)
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp, minWidth = if (primary) 160.dp else 0.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled || loading) 1f else 0.4f
            }
            .then(look)
            .clip(PillShape)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, enabled = clickable, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = fg, strokeWidth = 2.dp)
            Text(text, style = MaterialTheme.typography.labelLarge, color = fg)
        }
    }
}
