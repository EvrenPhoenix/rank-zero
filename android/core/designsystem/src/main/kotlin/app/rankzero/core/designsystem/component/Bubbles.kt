package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** One bubble's path: where it starts, how big it is, when it sets off and how it sways. */
private class Rise(val x: Float, val radiusDp: Float, val delay: Float, val sway: Float, val phase: Float)

/** Each bubble is on its way for this share of the whole effect. */
private const val LIFE = 0.55f

/**
 * A short rise of clear bubbles for celebrations (level up, new title, rank up): [count] bubbles
 * float up from the bottom with a gentle sway and fade near the top, for [durationMs], and then
 * nothing more is drawn. It is not a loop: it plays once when shown, in the draw phase only, and
 * not at all when the phone's animations are off or the content is off screen.
 */
@Composable
fun RisingBubbles(modifier: Modifier = Modifier, count: Int = 18, durationMs: Int = 3600) {
    if (!loopsAllowed()) return
    val time = remember { Animatable(0f) }
    LaunchedEffect(Unit) { time.animateTo(1f, tween(durationMs, easing = LinearEasing)) }
    val bubbles = remember(count) {
        val random = Random(count)
        List(count) { Rise(random.nextFloat(), 3f + random.nextFloat() * 8f, random.nextFloat() * (1f - LIFE), 6f + random.nextFloat() * 10f, random.nextFloat()) }
    }
    Canvas(modifier.fillMaxSize()) {
        val now = time.value
        if (now >= 1f) return@Canvas
        val rim = Stroke(1.dp.toPx())
        for (b in bubbles) {
            val t = (now - b.delay) / LIFE
            if (t <= 0f || t >= 1f) continue
            // Fade in quickly, out over the last third; bubbles grow a little as they rise.
            val fade = minOf(t / 0.12f, (1f - t) / 0.35f, 1f)
            val r = b.radiusDp.dp.toPx() * (0.85f + 0.3f * t)
            val y = size.height + r - (size.height * 0.9f + r) * t
            val x = size.width * b.x + b.sway.dp.toPx() * sin(2f * PI.toFloat() * (t * 1.6f + b.phase))
            val c = Offset(x, y)
            drawCircle(RzColors.Cyan.copy(alpha = 0.1f * fade), r, c)
            drawCircle(Color.White.copy(alpha = 0.5f * fade), r - rim.width / 2f, c, style = rim)
            drawCircle(Color.White.copy(alpha = 0.75f * fade), r * 0.28f, c + Offset(-r * 0.38f, -r * 0.38f))
        }
    }
}
