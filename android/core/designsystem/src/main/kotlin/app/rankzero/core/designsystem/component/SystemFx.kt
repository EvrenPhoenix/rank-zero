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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.designsystem.theme.WaterMotion
import kotlinx.coroutines.delay

/*
 * The System's surroundings in the "Water" look (docs/design/water-ui.md): deep water
 * with light from the surface behind every screen, windows that rise into place,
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

/** Water light: the surface glow and the shafts of light falling from it. */
private val SurfaceTeal = Color(0xFF2FB8D0)
private val ShallowWater = Color(0xFF0B2B40)
private val MidWater = Color(0xFF061A2C)

/** Light shafts: x at the top, width at the top, drift to the right by 60% height (fractions of the width). */
private val Shafts = listOf(floatArrayOf(0.1f, 0.07f, 0.14f), floatArrayOf(0.42f, 0.11f, 0.12f), floatArrayOf(0.74f, 0.06f, 0.1f))

/**
 * Deep, clear water behind every screen: shallow blue-green at the top fading to the deep void,
 * a soft glow from the surface above and three faint shafts of light. Static, and built once per
 * size, not on every frame something above it moves.
 */
fun Modifier.systemBackdrop(): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val depth = Brush.verticalGradient(0f to ShallowWater, 0.38f to MidWater, 1f to RzColors.Void)
    val surface = Brush.radialGradient(
        0f to SurfaceTeal.copy(alpha = 0.2f),
        1f to Color.Transparent,
        center = Offset(w * 0.5f, -h * 0.05f),
        radius = w * 0.95f,
    )
    val reach = h * 0.6f
    val shaftLight = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.035f), Color.Transparent), startY = 0f, endY = reach)
    val shafts = Shafts.map { (x, width, drift) ->
        Path().apply {
            moveTo(w * x, 0f)
            lineTo(w * (x + width), 0f)
            lineTo(w * (x + drift + width * 2f), reach)
            lineTo(w * (x + drift), reach)
            close()
        }
    }
    onDrawBehind {
        drawRect(depth)
        drawRect(surface)
        shafts.forEach { drawPath(it, shaftLight) }
    }
}

// ------------------------------------------------------------------ materialise

/**
 * The window rises into place like something buoyant: 16dp up from just below, from 97% size,
 * fading in, settling with a hint of overshoot (about half a second). Content is tappable at once.
 */
@Composable
fun Modifier.materialize(enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, WaterMotion.rise) }
    return graphicsLayer {
        val p = progress.value
        alpha = (p * 1.6f).coerceIn(0f, 1f)
        translationY = (1f - p) * 16.dp.toPx()
        val scale = 0.97f + 0.03f * p
        scaleX = scale
        scaleY = scale
    }
}

// ------------------------------------------------------------------ typed System lines

/** System lines already typed in this app run: they appear at once after that. */
private val typedOnce = mutableSetOf<String>()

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
            val step = (720L / text.length.coerceAtLeast(1)).coerceIn(8L, 24L)
            while (shown < text.length) {
                delay(step)
                shown++
            }
        }
        typedOnce += text
    }
    Box(modifier.clearAndSetSemantics { contentDescription = text }) {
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
