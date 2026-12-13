package app.rankzero.core.designsystem.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Motion in the "Obsidian" look (docs/design/ui-direction.md): quick, precise and purposeful.
 * Things ease into place without overshoot; nothing bounces or loops on everyday screens.
 */
object RzMotion {
    /** Panels and notices appearing: fade in and move up a few dp. */
    val enter: AnimationSpec<Float> = tween(durationMillis = 220, easing = FastOutSlowInEasing)

    /** Pressing a control in. */
    val press: AnimationSpec<Float> = tween(durationMillis = 90)

    /** Letting go: straight back, no overshoot. */
    val release: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 900f)

    /** How far a pressed button sinks. */
    const val PRESS_SCALE = 0.98f
}
