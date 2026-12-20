package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.designsystem.theme.RzMotion

/** Firm, slightly rounded corners: precise rather than playful. */
private val ButtonShape = RoundedCornerShape(14.dp)

/**
 * Primary call-to-action in the "Obsidian" look (docs/design/ui-direction.md): a solid accent
 * button with a fine light edge along its top, a soft glow and dark text. Minimum 52dp tall.
 *
 * Feedback is instant: the button sinks slightly and ripples the moment a finger lands, and
 * returns without overshoot on release. Pass [loading] while waiting for the server: the button keeps its look,
 * shows a spinner and ignores further taps (no double submits).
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

/** Secondary action: a quiet 1dp outline with light text (e.g. "Daily check-in", "Back"). */
@Composable
fun LineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PillButton(text, onClick, modifier, enabled, loading = false, primary = false)
}

/** The look of an action in a [SystemDialog]. */
internal enum class ActionTone { PRIMARY, SECONDARY, DANGER }

/**
 * A dialog's action: [GlowButton] ([ActionTone.PRIMARY]), [LineButton] ([ActionTone.SECONDARY]) or a
 * red outline that deletes, leaves or blocks ([ActionTone.DANGER]), without the primary button's
 * 160dp minimum width, so two can share a row.
 */
@Composable
internal fun DialogButton(text: String, onClick: () -> Unit, tone: ActionTone, modifier: Modifier = Modifier, enabled: Boolean = true) {
    PillButton(text, onClick, modifier, enabled = enabled, loading = false, primary = tone == ActionTone.PRIMARY, minWidth = 0.dp, danger = tone == ActionTone.DANGER)
}

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    loading: Boolean,
    primary: Boolean,
    minWidth: Dp = if (primary) 160.dp else 0.dp,
    danger: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) RzMotion.PRESS_SCALE else 1f,
        if (pressed) RzMotion.press else RzMotion.release,
        label = "press",
    )
    val clickable = enabled && !loading
    val haptics = rememberSystemHaptics()
    val fg = when {
        primary -> RzColors.OnAccent
        danger -> RzColors.Danger
        else -> RzColors.TextPrimary
    }
    val look = when {
        primary -> Modifier.primaryFill(ButtonShape, glow = enabled)
        danger -> Modifier.outline(ButtonShape, RzColors.Danger.copy(alpha = 0.5f))
        else -> Modifier.outline(ButtonShape)
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp, minWidth = minWidth)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled || loading) 1f else 0.4f
            }
            .then(look)
            .clip(ButtonShape)
            .clickable(interactionSource = interaction, indication = LocalIndication.current, enabled = clickable, role = Role.Button) {
                haptics.tap()
                onClick()
            }
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading) CircularProgressIndicator(Modifier.size(16.dp), color = fg, strokeWidth = 2.dp)
            // Centred, so a label that wraps at large text sizes stays balanced in the button.
            Text(text, style = MaterialTheme.typography.labelLarge, color = fg, textAlign = TextAlign.Center)
        }
    }
}
