package app.rankzero.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Original animated stick-figure illustrations for every exercise (side view),
 * drawn in a 100x100 box. Two keyframes per exercise, eased back and forth.
 */
data class Pose(
    val head: Offset, val shoulder: Offset, val elbow: Offset, val hand: Offset,
    val hip: Offset, val knee: Offset, val foot: Offset,
    val elbow2: Offset? = null, val hand2: Offset? = null, val knee2: Offset? = null, val foot2: Offset? = null,
)

sealed interface Prop {
    data class Wall(val x: Float) : Prop
    data class Box(val left: Float, val top: Float, val right: Float) : Prop // counter / chair seat
    data class Chair(val left: Float, val seatY: Float, val right: Float) : Prop
}

data class ExerciseAnim(val a: Pose, val b: Pose, val props: List<Prop> = emptyList(), val floorY: Float = 92f, val periodMs: Int = 1800)

private fun o(x: Float, y: Float) = Offset(x, y)
private fun lerp(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
private fun lerp(a: Offset?, b: Offset?, t: Float) = if (a != null && b != null) lerp(a, b, t) else a ?: b
private fun lerp(a: Pose, b: Pose, t: Float) = Pose(
    lerp(a.head, b.head, t), lerp(a.shoulder, b.shoulder, t), lerp(a.elbow, b.elbow, t), lerp(a.hand, b.hand, t),
    lerp(a.hip, b.hip, t), lerp(a.knee, b.knee, t), lerp(a.foot, b.foot, t),
    lerp(a.elbow2, b.elbow2, t), lerp(a.hand2, b.hand2, t), lerp(a.knee2, b.knee2, t), lerp(a.foot2, b.foot2, t),
)

/** Upper intersection of circles (c1, r1) and (c2, r2). */
private fun intersect(c1: Offset, r1: Float, c2: Offset, r2: Float): Offset {
    val dx = c2.x - c1.x; val dy = c2.y - c1.y
    val d = hypot(dx, dy).coerceIn(0.01f, r1 + r2 - 0.01f)
    val a = (r1 * r1 - r2 * r2 + d * d) / (2 * d)
    val h = sqrt((r1 * r1 - a * a).coerceAtLeast(0f))
    val px = c1.x + a * dx / d; val py = c1.y + a * dy / d
    val p1 = o(px + h * dy / d, py - h * dx / d); val p2 = o(px - h * dy / d, py + h * dx / d)
    return if (p1.y < p2.y) p1 else p2
}

/** Push-up family: body straight from support (feet or knees) to shoulders, hands on a surface; IK for arms. */
private fun pushPose(support: Offset, hands: Offset, bodyLen: Float, armLen: Float, onKnees: Boolean): Pose {
    val shoulder = intersect(support, bodyLen, hands, armLen)
    val dir = (shoulder - support) / hypot(shoulder.x - support.x, shoulder.y - support.y)
    val legLen = if (onKnees) 18f else 36f
    val hip = support + dir * legLen
    val knee = if (onKnees) support else support + dir * 18f
    val foot = if (onKnees) support + o(-14f, -8f) else support
    val elbow = intersect(shoulder, 15f, hands, 14f).let { e -> if (armLen > 27f) lerp(shoulder, hands, 0.52f) else e }
    return Pose(shoulder + dir * 10f, shoulder, elbow, hands, hip, knee, foot)
}

private fun push(support: Offset, hands: Offset, onKnees: Boolean = false, props: List<Prop> = emptyList(), floor: Float = 92f): ExerciseAnim {
    val body = if (onKnees) 48f else 66f
    return ExerciseAnim(pushPose(support, hands, body, 28.5f, onKnees), pushPose(support, hands, body, 17f, onKnees), props, floor)
}

private val STAND = Pose(o(50f, 12f), o(50f, 22f), o(56f, 36f), o(60f, 48f), o(50f, 52f), o(50f, 72f), o(50f, 91f))
private fun stand(dx: Float = 0f) = Pose(o(50f + dx, 12f), o(50f + dx, 22f), o(60f + dx, 30f), o(70f + dx, 32f), o(50f + dx, 52f), o(50f + dx, 72f), o(50f + dx, 91f))

private val LIE_A = Pose(o(18f, 82f), o(28f, 84f), o(30f, 70f), o(32f, 58f), o(58f, 85f), o(62f, 68f), o(77f, 68f))

private val ANIMS: Map<String, ExerciseAnim> = mapOf(
    "wall_pushup" to push(o(42f, 91f), o(84f, 30f), props = listOf(Prop.Wall(86f))),
    "incline_pushup_high" to push(o(22f, 91f), o(76f, 56f), props = listOf(Prop.Box(74f, 56f, 98f))),
    "incline_pushup_low" to push(o(14f, 91f), o(80f, 70f), props = listOf(Prop.Chair(74f, 70f, 98f))),
    "knee_pushup" to push(o(32f, 91f), o(80f, 91f), onKnees = true),
    "negative_pushup" to push(o(12f, 91f), o(80f, 91f)).let { it.copy(periodMs = 3200) },
    "full_pushup" to push(o(12f, 91f), o(80f, 91f)),
    "diamond_pushup" to push(o(12f, 91f), o(76f, 91f)),
    "decline_pushup" to push(o(10f, 70f), o(80f, 91f), props = listOf(Prop.Chair(0f, 70f, 18f))),

    "sit_to_stand" to ExerciseAnim(Pose(o(56f, 27f), o(50f, 36f), o(54f, 50f), o(58f, 62f), o(42f, 64f), o(60f, 65f), o(60f, 91f)), STAND, listOf(Prop.Chair(28f, 67f, 50f))),
    "box_squat" to ExerciseAnim(stand(), Pose(o(60f, 32f), o(55f, 41f), o(66f, 45f), o(78f, 45f), o(40f, 66f), o(58f, 70f), o(56f, 91f)), listOf(Prop.Chair(24f, 68f, 44f))),
    "bodyweight_squat" to ExerciseAnim(stand(), Pose(o(59f, 38f), o(54f, 47f), o(65f, 50f), o(78f, 50f), o(40f, 72f), o(60f, 72f), o(56f, 91f))),
    "split_squat" to ExerciseAnim(
        Pose(o(48f, 12f), o(48f, 22f), o(48f, 36f), o(48f, 50f), o(48f, 54f), o(60f, 72f), o(64f, 91f), knee2 = o(38f, 72f), foot2 = o(30f, 90f)),
        Pose(o(48f, 25f), o(48f, 35f), o(48f, 49f), o(48f, 62f), o(48f, 67f), o(66f, 72f), o(64f, 91f), knee2 = o(42f, 86f), foot2 = o(30f, 90f)),
    ),
    "reverse_lunge" to ExerciseAnim(
        Pose(o(50f, 12f), o(50f, 22f), o(52f, 36f), o(52f, 50f), o(50f, 52f), o(52f, 72f), o(54f, 91f), knee2 = o(50f, 72f), foot2 = o(50f, 91f)),
        Pose(o(48f, 25f), o(48f, 35f), o(48f, 49f), o(48f, 62f), o(48f, 67f), o(66f, 72f), o(64f, 91f), knee2 = o(40f, 86f), foot2 = o(26f, 90f)),
    ),
    "rear_foot_split_squat" to ExerciseAnim(
        Pose(o(52f, 12f), o(52f, 22f), o(52f, 36f), o(52f, 50f), o(52f, 54f), o(62f, 72f), o(64f, 91f), knee2 = o(40f, 66f), foot2 = o(22f, 66f)),
        Pose(o(52f, 25f), o(52f, 35f), o(52f, 49f), o(52f, 62f), o(52f, 67f), o(68f, 74f), o(64f, 91f), knee2 = o(42f, 80f), foot2 = o(22f, 66f)),
        listOf(Prop.Chair(8f, 68f, 26f)),
    ),
    "assisted_single_leg_squat" to ExerciseAnim(
        Pose(o(46f, 12f), o(46f, 22f), o(62f, 26f), o(76f, 28f), o(46f, 52f), o(46f, 72f), o(46f, 91f), knee2 = o(56f, 66f), foot2 = o(66f, 72f)),
        Pose(o(56f, 40f), o(52f, 50f), o(64f, 48f), o(76f, 46f), o(38f, 72f), o(54f, 76f), o(46f, 91f), knee2 = o(60f, 80f), foot2 = o(76f, 84f)),
        listOf(Prop.Wall(80f)),
    ),

    "dead_bug" to ExerciseAnim(
        LIE_A.copy(elbow2 = o(30f, 70f), hand2 = o(32f, 58f), knee2 = o(62f, 68f), foot2 = o(77f, 68f)),
        LIE_A.copy(elbow = o(18f, 80f), hand = o(8f, 84f), knee = o(74f, 82f), foot = o(90f, 86f), elbow2 = o(30f, 70f), hand2 = o(32f, 58f), knee2 = o(62f, 68f), foot2 = o(77f, 68f)),
    ),
    "crunch" to ExerciseAnim(
        Pose(o(20f, 84f), o(30f, 86f), o(24f, 78f), o(18f, 80f), o(56f, 86f), o(68f, 70f), o(80f, 89f)),
        Pose(o(27f, 73f), o(35f, 79f), o(28f, 70f), o(24f, 72f), o(56f, 86f), o(68f, 70f), o(80f, 89f)),
    ),
    "knee_plank" to ExerciseAnim(
        Pose(o(22f, 70f), o(30f, 74f), o(30f, 89f), o(42f, 89f), o(60f, 80f), o(76f, 89f), o(90f, 80f)),
        Pose(o(22f, 71f), o(30f, 75f), o(30f, 89f), o(42f, 89f), o(60f, 81f), o(76f, 89f), o(90f, 80f)), periodMs = 3000,
    ),
    "plank" to ExerciseAnim(
        Pose(o(18f, 70f), o(26f, 74f), o(26f, 89f), o(38f, 89f), o(58f, 79f), o(74f, 83f), o(92f, 89f)),
        Pose(o(18f, 71f), o(26f, 75f), o(26f, 89f), o(38f, 89f), o(58f, 80f), o(74f, 84f), o(92f, 89f)), periodMs = 3000,
    ),
    "sit_up" to ExerciseAnim(
        Pose(o(18f, 84f), o(28f, 86f), o(36f, 78f), o(44f, 74f), o(56f, 86f), o(68f, 70f), o(80f, 89f)),
        Pose(o(52f, 50f), o(50f, 60f), o(58f, 68f), o(66f, 70f), o(56f, 86f), o(68f, 70f), o(80f, 89f)),
    ),
    "hollow_hold" to ExerciseAnim(
        Pose(o(24f, 76f), o(32f, 81f), o(20f, 77f), o(10f, 74f), o(55f, 88f), o(72f, 84f), o(90f, 78f)),
        Pose(o(24f, 75f), o(32f, 80f), o(20f, 76f), o(10f, 73f), o(55f, 88f), o(72f, 83f), o(90f, 77f)), periodMs = 3000,
    ),
    "v_up" to ExerciseAnim(
        Pose(o(14f, 86f), o(24f, 87f), o(14f, 87f), o(4f, 87f), o(52f, 88f), o(70f, 88f), o(88f, 88f)),
        Pose(o(36f, 60f), o(42f, 68f), o(52f, 58f), o(62f, 48f), o(52f, 88f), o(60f, 70f), o(68f, 52f)),
    ),

    "easy_walk" to walk(),
    "brisk_walk" to walk(fast = true),
    "walk_jog_intervals" to jog(),
    "easy_jog" to jog(),
    "steady_jog" to jog(),
    "long_jog" to jog(),
    "endurance_run" to jog(),

    "mobility_flow" to ExerciseAnim(STAND.copy(elbow = o(50f, 8f), hand = o(50f, -4f), elbow2 = o(50f, 8f), hand2 = o(50f, -4f)), STAND.copy(elbow = o(64f, 24f), hand = o(78f, 26f), elbow2 = o(36f, 24f), hand2 = o(22f, 26f)), periodMs = 3200),
    "gentle_mobility" to ExerciseAnim(STAND.copy(elbow = o(62f, 18f), hand = o(70f, 8f)), STAND.copy(elbow = o(58f, 34f), hand = o(66f, 44f)), periodMs = 3600),
)

private fun walk(fast: Boolean = false) = ExerciseAnim(
    Pose(o(52f, 12f), o(51f, 22f), o(58f, 36f), o(62f, 48f), o(50f, 52f), o(58f, 71f), o(64f, 90f), elbow2 = o(44f, 36f), hand2 = o(40f, 48f), knee2 = o(44f, 71f), foot2 = o(36f, 90f)),
    Pose(o(52f, 12f), o(51f, 22f), o(44f, 36f), o(40f, 48f), o(50f, 52f), o(44f, 71f), o(36f, 90f), elbow2 = o(58f, 36f), hand2 = o(62f, 48f), knee2 = o(58f, 71f), foot2 = o(64f, 90f)),
    periodMs = if (fast) 900 else 1300,
)

private fun jog() = ExerciseAnim(
    Pose(o(56f, 14f), o(54f, 24f), o(62f, 34f), o(68f, 28f), o(50f, 54f), o(62f, 66f), o(60f, 84f), elbow2 = o(46f, 36f), hand2 = o(42f, 46f), knee2 = o(46f, 72f), foot2 = o(34f, 82f)),
    Pose(o(56f, 14f), o(54f, 24f), o(46f, 36f), o(42f, 46f), o(50f, 54f), o(46f, 72f), o(34f, 82f), elbow2 = o(62f, 34f), hand2 = o(68f, 28f), knee2 = o(62f, 66f), foot2 = o(60f, 84f)),
    periodMs = 700,
)

fun hasIllustration(exerciseId: String) = exerciseId in ANIMS

/** The disc is a clear bubble: deep water inside, lit from the top left. */
private val DiscFill = listOf(Color(0xFF16364F), Color(0xFF0A1A2C))

private val drawDisc: CacheDrawScope.() -> DrawResult = {
    val side = minOf(size.width, size.height)
    val c = Offset(size.width / 2f, size.height / 2f)
    val r = side / 2f
    val fill = Brush.radialGradient(DiscFill, c + Offset(-r * 0.25f, -r * 0.3f), r * 1.25f)
    val rimWidth = 1.dp.toPx()
    val rim = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.45f),
        0.45f to Color.White.copy(alpha = 0.08f),
        1f to RzColors.Cyan.copy(alpha = 0.38f),
        startY = c.y - r,
        endY = c.y + r,
    )
    val glintInset = r * 0.16f
    val glint = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
    onDrawBehind {
        drawCircle(fill, r, c)
        drawCircle(rim, r - rimWidth / 2f, c, style = Stroke(rimWidth))
        // The bubble's glint: a short curve of light inside the top-left rim.
        drawArc(
            Color.White.copy(alpha = 0.32f),
            startAngle = 200f,
            sweepAngle = 48f,
            useCenter = false,
            topLeft = Offset(c.x - r + glintInset, c.y - r + glintInset),
            size = Size((r - glintInset) * 2f, (r - glintInset) * 2f),
            style = glint,
        )
    }
}

@Composable
fun ExerciseFigure(exerciseId: String, description: String, modifier: Modifier = Modifier, animate: Boolean = true, framed: Boolean = false) {
    val anim = ANIMS[exerciseId] ?: ANIMS.getValue("mobility_flow")
    // Only a moving figure runs a loop: a still one (lists), one on a page that isn't on screen,
    // or any with the phone's animations off draws its first pose and requests no frames.
    val t = if (animate && loopsAllowed()) {
        rememberInfiniteTransition(label = "figure").animateFloat(
            0f, 1f, infiniteRepeatable(tween(anim.periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "t",
        )
    } else {
        null
    }
    Canvas(
        modifier
            .semantics { contentDescription = description }
            // Halo look: the figure sits in a round, softly lit disc with a faint cyan edge. The disc
            // doesn't move, so its gradient is built once per size, not on every animation frame.
            .then(if (framed) Modifier.drawWithCache(drawDisc) else Modifier),
    ) {
        val side = minOf(size.width, size.height)
        val scale = side * (if (framed) 0.7f else 1f) / 100f
        val ox = (size.width - 100f * scale) / 2f
        val oy = (size.height - 100f * scale) / 2f
        fun p(v: Offset) = Offset(ox + v.x * scale, oy + v.y * scale)
        val line = RzColors.Line
        // floor + props
        drawLine(line, p(o(0f, anim.floorY)), p(o(100f, anim.floorY)), 1.5f * scale)
        anim.props.forEach { drawProp(it, ::p, scale, line) }
        val pose = if (t != null) lerp(anim.a, anim.b, t.value) else anim.a
        drawFigure(pose, ::p, scale)
    }
}

private fun DrawScope.drawProp(prop: Prop, p: (Offset) -> Offset, scale: Float, color: Color) {
    val w = 2f * scale
    when (prop) {
        is Prop.Wall -> drawLine(color, p(o(prop.x, 0f)), p(o(prop.x, 92f)), w * 1.5f)
        is Prop.Box -> drawRect(color, p(o(prop.left, prop.top)), Size((prop.right - prop.left) * scale, (92f - prop.top) * scale), style = Stroke(w))
        is Prop.Chair -> {
            drawLine(color, p(o(prop.left, prop.seatY)), p(o(prop.right, prop.seatY)), w * 1.5f)
            drawLine(color, p(o(prop.left + 2f, prop.seatY)), p(o(prop.left + 2f, 92f)), w)
            drawLine(color, p(o(prop.right - 2f, prop.seatY)), p(o(prop.right - 2f, 92f)), w)
            drawLine(color, p(o(prop.right - 2f, prop.seatY)), p(o(prop.right - 2f, prop.seatY - 20f)), w)
        }
    }
}

private fun DrawScope.drawFigure(f: Pose, p: (Offset) -> Offset, scale: Float) {
    val brush = Brush.linearGradient(listOf(RzColors.Cyan, RzColors.Azure), p(f.head), p(f.foot))
    val w = 4f * scale
    fun bone(a: Offset, b: Offset, alpha: Float = 1f) = drawLine(brush, p(a), p(b), w, StrokeCap.Round, alpha = alpha)
    // far-side limbs first, dimmer
    if (f.knee2 != null && f.foot2 != null) { bone(f.hip, f.knee2, 0.45f); bone(f.knee2, f.foot2, 0.45f) }
    if (f.elbow2 != null && f.hand2 != null) { bone(f.shoulder, f.elbow2, 0.45f); bone(f.elbow2, f.hand2, 0.45f) }
    bone(f.hip, f.shoulder)
    bone(f.hip, f.knee); bone(f.knee, f.foot)
    bone(f.shoulder, f.elbow); bone(f.elbow, f.hand)
    drawCircle(brush, 5.5f * scale, p(f.head))
}
