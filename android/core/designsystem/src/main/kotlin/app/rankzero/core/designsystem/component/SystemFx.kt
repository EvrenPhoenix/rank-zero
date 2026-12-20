package app.rankzero.core.designsystem.component

import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.designsystem.theme.RzMotion
import kotlinx.coroutines.delay

/*
 * The System's surroundings in the "Obsidian" look (docs/design/ui-direction.md): a near-black
 * background with a faint cool depth behind every screen, windows that ease into place,
 * System lines that type out, haptic ticks and a live status readout. All effects run in the draw phase (no recomposition per
 * frame) and follow the phone's "remove animations" setting.
 */

// ------------------------------------------------------------------ haptics

/** Short, system-like haptic ticks. Respects the phone's touch-feedback setting. */
class SystemHaptics internal constructor(private val view: View) {
    /** Primary action (buttons). */
    fun tap() {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** Selection change (chips, tabs, steppers). */
    fun tick() {
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Something completed (a set, a save). */
    fun confirm() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            tap()
        }
    }
}

@Composable
fun rememberSystemHaptics(): SystemHaptics {
    val view = LocalView.current
    return remember(view) { SystemHaptics(view) }
}

/** True when the phone's "Remove animations" (animator scale 0) is on. */
@Composable
fun reducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * Whether this content is on screen. The main screen's pager keeps the pages next to the visible
 * one ready (composed, not drawn) and turns this off for them, so their looping animations stop
 * ticking while nobody can see them.
 */
val LocalOnScreen = compositionLocalOf { true }

/** True when this content may run looping animations: it is on screen and the phone allows motion. */
@Composable
fun loopsAllowed(): Boolean = LocalOnScreen.current && !reducedMotion()

// ------------------------------------------------------------------ backdrop

/** A faint cool depth at the top of the screen. */
private val Depth = Color(0xFF0E1726)

/**
 * The background behind every screen: near-black with a faint cool depth from the top, quiet
 * enough that panels and text lead. Static, and built once per size, not on every frame
 * something above it moves.
 */
fun Modifier.systemBackdrop(): Modifier = drawWithCache {
    val depth = Brush.radialGradient(
        0f to Depth,
        1f to RzColors.Void,
        center = Offset(size.width * 0.5f, 0f),
        radius = size.maxDimension * 0.75f,
    )
    onDrawBehind {
        drawRect(RzColors.Void)
        drawRect(depth)
    }
}

// ------------------------------------------------------------------ materialise

/**
 * The window eases into place: it fades in while moving up 8dp, in about a fifth of a second,
 * with no overshoot. Content is tappable at once.
 */
@Composable
fun Modifier.materialize(enabled: Boolean = true): Modifier {
    if (!enabled || reducedMotion()) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, RzMotion.enter) }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 8.dp.toPx()
    }
}

// ------------------------------------------------------------------ typed System lines

/** System lines already typed in this app run: they appear at once after that. */
private val typedOnce: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/**
 * A System line that types itself out once (at most ~0.7 s). Space for the full text is reserved, so nothing below jumps.
 * Screen readers get the whole line at once.
 */
@Composable
fun SystemText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val instant = reducedMotion() || text in typedOnce
    var shown by remember(text) { mutableIntStateOf(if (instant) text.length else 0) }
    LaunchedEffect(text) {
        if (shown < text.length) {
            val count = text.codePointCount(0, text.length).coerceAtLeast(1)
            val step = (720L / count).coerceIn(8L, 24L)
            while (shown < text.length) {
                delay(step)
                shown = (shown + Character.charCount(text.codePointAt(shown))).coerceAtMost(text.length)
            }
        }
        typedOnce += text
    }
    // Said as text, not a description, so it joins any text merged beside it instead of hiding it.
    Box(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) {
        Text(text, style = style, color = Color.Transparent) // reserves the final size
        Text(if (shown < text.length) text.take(shown) else text, style = style, color = color)
    }
}

// ------------------------------------------------------------------ status readout

/** Small status light; [pulsing] for work in progress. Animates in the draw phase only. */
@Composable
fun StatusDot(color: Color, pulsing: Boolean, modifier: Modifier = Modifier) {
    val alpha = if (pulsing && loopsAllowed()) {
        val t = rememberInfiniteTransition(label = "statusDot")
        t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    } else {
        null
    }
    Box(
        modifier
            .size(8.dp)
            .graphicsLayer { this.alpha = alpha?.value ?: 1f }
            .background(color, CircleShape),
    )
}

/** One-line HUD readout, e.g. "● SYSTEM ONLINE". */
@Composable
fun SystemStatus(text: String, color: Color, pulsing: Boolean, modifier: Modifier = Modifier) {
    // Same geometry and type as SystemLabel (dot centred 6dp in, text 18dp in), so the two line up when stacked.
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StatusDot(color, pulsing, Modifier.padding(start = 2.dp))
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, letterSpacing = 1.4.sp),
            color = color,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
