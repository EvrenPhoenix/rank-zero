package app.rankzero.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

/*
 * Glass and bubbles in the "Water" look (docs/design/water-ui.md). Drawn, not blurred:
 * a translucent fill, a rim lit from above and a highlight, so Android 8 to 16 (and the
 * screenshot tests) draw them the same, with no RenderEffect or shader cost.
 */

private val White = Color.White

/** Glass fill: a little white over the water, more at the top. */
private val GlassFill = Brush.verticalGradient(listOf(White.copy(alpha = 0.07f), White.copy(alpha = 0.025f)))

/** A faint diagonal sheen from the top left. */
private val GlassSheen = Brush.linearGradient(0f to White.copy(alpha = 0.04f), 0.45f to Color.Transparent)

/** Light entering the top of an emphasised layer. */
private val GlassLight = Brush.verticalGradient(0f to RzColors.Cyan.copy(alpha = 0.09f), 0.45f to Color.Transparent)

/** The rim: lit from above, quiet along the sides, gathering aqua at the bottom like a drop. */
private val Rim = Brush.verticalGradient(
    0f to White.copy(alpha = 0.34f),
    0.33f to White.copy(alpha = 0.07f),
    0.66f to White.copy(alpha = 0.03f),
    1f to RzColors.Cyan.copy(alpha = 0.2f),
)
private val RimBright = Brush.verticalGradient(
    0f to White.copy(alpha = 0.5f),
    0.33f to White.copy(alpha = 0.12f),
    0.66f to RzColors.Cyan.copy(alpha = 0.08f),
    1f to RzColors.Cyan.copy(alpha = 0.42f),
)

/**
 * Clear glass for a layer (panels, secondary buttons, chips): a translucent fill and a rim lit
 * from above. No glow. [emphasis] catches more light, for the one layer that matters most on
 * a screen.
 */
fun Modifier.glass(shape: Shape, emphasis: Boolean = false): Modifier =
    background(GlassFill, shape)
        .background(GlassSheen, shape)
        .then(if (emphasis) Modifier.background(GlassLight, shape) else Modifier)
        .border(1.dp, if (emphasis) RimBright else Rim, shape)

/** Bright water, lighter at the top left and deeper at the bottom right. */
private val DropletFill = Brush.linearGradient(listOf(RzColors.ButtonStart, RzColors.ButtonEnd))

/** Light on the drop: a sheen over its upper half and light gathering inside its bottom. */
private val DropletSheen = Brush.verticalGradient(0f to White.copy(alpha = 0.26f), 0.5f to Color.Transparent)
private val DropletGlow = Brush.verticalGradient(0.6f to Color.Transparent, 1f to White.copy(alpha = 0.16f))

/** A rim that is bright where light enters at the top. */
private val DropletRim = Brush.verticalGradient(
    0f to White.copy(alpha = 0.7f),
    0.5f to White.copy(alpha = 0.12f),
    1f to White.copy(alpha = 0.3f),
)

private val DropletShadow = Shadow(radius = 20.dp, color = RzColors.Cyan, offset = DpOffset(0.dp, 8.dp), alpha = 0.26f)

/**
 * A droplet of bright water (aqua into azure) for primary actions: a sheen, light gathering at
 * the bottom, a glint inside the left curve and a lit rim. Put dark ([RzColors.OnWater]) text
 * or icons on it. [glow] adds a soft aqua shadow beneath; leave it off for anything that moves.
 */
fun Modifier.droplet(shape: Shape, glow: Boolean = true): Modifier =
    then(if (glow) Modifier.dropShadow(shape, DropletShadow) else Modifier)
        .background(DropletFill, shape)
        .background(DropletSheen, shape)
        .background(DropletGlow, shape)
        .drawBehind { drawGlint(size.height / 2f, 0.6f) }
        .border(1.dp, DropletRim, shape)

/**
 * A clear water bubble filling this element (a circle when square, a pill when wider):
 * a translucent aqua body, a sheen over its upper half, light gathering at the bottom,
 * a rim lit from above and a short glint of light inside the left curve.
 * [tint] colours the body and the lower rim (aqua by default).
 */
fun Modifier.waterBubble(tint: Color = RzColors.Cyan, deep: Color = RzColors.Azure): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val r = minOf(w, h) / 2f
    val corner = CornerRadius(r, r)
    val stroke = 1.2.dp.toPx()
    val body = Brush.verticalGradient(listOf(tint.copy(alpha = 0.24f), deep.copy(alpha = 0.14f)))
    val sheen = Brush.verticalGradient(0f to White.copy(alpha = 0.16f), 0.5f to Color.Transparent)
    val glint = Brush.verticalGradient(0.55f to Color.Transparent, 1f to tint.copy(alpha = 0.26f))
    val rim = Brush.verticalGradient(0f to White.copy(alpha = 0.62f), 0.45f to White.copy(alpha = 0.12f), 1f to tint.copy(alpha = 0.5f))
    val half = stroke / 2f
    onDrawBehind {
        drawRoundRect(body, cornerRadius = corner)
        drawRoundRect(sheen, cornerRadius = corner)
        drawRoundRect(glint, cornerRadius = corner)
        drawRoundRect(rim, topLeft = Offset(half, half), size = Size(w - stroke, h - stroke), cornerRadius = CornerRadius(r - half, r - half), style = Stroke(stroke))
        drawGlint(r, 0.55f)
    }
}

/**
 * The glint of a bubble or droplet: a short curve of light just inside the upper left of the
 * left end (radius [r]), the way light catches the curve of a drop.
 */
internal fun DrawScope.drawGlint(r: Float, alpha: Float) {
    val inset = r * 0.22f
    val d = (r - inset) * 2f
    drawArc(
        White.copy(alpha = alpha),
        startAngle = 196f,
        sweepAngle = 46f,
        useCenter = false,
        topLeft = Offset(inset, size.height / 2f - (r - inset)),
        size = Size(d, d),
        style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round),
    )
}
