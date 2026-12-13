package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.designsystem.theme.WaterMotion

/** Fully rounded ends, like the ring of the S monogram. */
private val PillShape = RoundedCornerShape(percent = 50)

/** Bright water, lighter at the top left and deeper at the bottom right. */
private val DropletFill = Brush.linearGradient(listOf(RzColors.ButtonStart, RzColors.ButtonEnd))

/** Light gathering inside the bottom of the drop. */
private val DropletGlint = Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.White.copy(alpha = 0.16f))

/** A rim that is bright where light enters at the top. */
private val DropletRim = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.7f),
    0.5f to Color.White.copy(alpha = 0.12f),
    1f to Color.White.copy(alpha = 0.3f),
)

private val DropletShadow = Shadow(radius = 20.dp, color = RzColors.Cyan, offset = DpOffset(0.dp, 8.dp), alpha = 0.26f)

/** Light on the drop: a sheen over its upper half and a glint inside the left curve. */
private val DropletSheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 0.5f to Color.Transparent)
private val Glint = Modifier.drawBehind { drawGlint(size.height / 2f, 0.6f) }

/**
 * Primary call-to-action in the "Water" look (docs/design/water-ui.md): a droplet of bright
 * water (aqua into azure) with a glossy highlight, a lit rim and dark text. Minimum 52dp tall.
 *
 * Feedback is instant: the button squishes and ripples the moment a finger lands and wobbles
 * back on release. Pass [loading] while waiting for the server: the button keeps its look,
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

/** Secondary action: a pill of clear glass with foam text (e.g. "Daily check-in", "Back"). */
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
    val scale by animateFloatAsState(
        if (pressed) WaterMotion.PRESS_SCALE else 1f,
        if (pressed) WaterMotion.press else WaterMotion.wobble,
        label = "press",
    )
    val clickable = enabled && !loading
    val haptics = rememberSystemHaptics()
    val fg = if (primary) RzColors.OnWater else RzColors.SoftCyan
    val look = if (primary) {
        Modifier
            .then(if (enabled) Modifier.dropShadow(PillShape, DropletShadow) else Modifier)
            .background(DropletFill, PillShape)
            .background(DropletSheen, PillShape)
            .background(DropletGlint, PillShape)
            .then(Glint)
            .border(1.dp, DropletRim, PillShape)
    } else {
        Modifier.glass(PillShape)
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
