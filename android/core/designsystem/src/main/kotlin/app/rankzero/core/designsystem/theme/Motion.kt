package app.rankzero.core.designsystem.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Motion in the "Water" look (docs/design/water-ui.md): physics springs after Material 3
 * Expressive. Spatial springs (position, size, scale) may overshoot a little; effects
 * springs (alpha, colour) never do.
 */
object WaterMotion {
    /** Panels and notices rising into place. */
    val rise: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 200f)

    /** Position and size changes: bubbles, selections. */
    val settle: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 380f)

    /** Release after a press: one small wobble back. */
    val wobble: SpringSpec<Float> = spring(dampingRatio = 0.55f, stiffness = 800f)

    /** Squish on press, no overshoot. */
    val press: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 1600f)

    /** Alpha and colour. */
    val fade: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 1600f)

    /** How far a pressed control squishes. */
    const val PRESS_SCALE = 0.96f
}
