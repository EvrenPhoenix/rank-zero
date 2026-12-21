package app.rankzero.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.cos
import kotlin.math.sin

/** Chips and stepper buttons: firm corners, like the buttons. */
private val ChipShape = RoundedCornerShape(12.dp)
private val StepShape = RoundedCornerShape(14.dp)

/** On/off switch: cyan when on, a visible outlined track with a muted thumb when off. */
@Composable
fun RzSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            // On: a dark thumb on the accent. Off: a muted thumb inside a quiet outline.
            checkedThumbColor = RzColors.OnAccent,
            checkedTrackColor = RzColors.Cyan,
            checkedBorderColor = RzColors.Cyan,
            uncheckedThumbColor = RzColors.TextMuted,
            uncheckedTrackColor = RzColors.Panel,
            uncheckedBorderColor = RzColors.Hairline,
        ),
    )
}

/** Selectable chip (multi- or single-select): a quiet outline, a crisp accent edge when selected. 44dp min height for touch. */
@Composable
fun RzChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, role: Role = Role.Checkbox, compact: Boolean = false) {
    val haptics = rememberSystemHaptics()
    Box(
        modifier
            .defaultMinSize(minHeight = 44.dp)
            .then(if (selected) Modifier.selectedFill(ChipShape) else Modifier.outline(ChipShape))
            .clip(ChipShape)
            // Checkbox for pick-many, RadioButton for pick-one, Button for chips that act at once.
            .clickable(enabled = enabled, role = role) {
                haptics.tick()
                onClick()
            }
            .then(if (role == Role.Button) Modifier else Modifier.semantics { this.selected = selected })
            .padding(horizontal = if (compact) 2.dp else 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            maxLines = 1,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) RzColors.TextPrimary else RzColors.TextMuted,
            // A compact chip shares its row with others (the week's days): at large text sizes the
            // label shrinks to fit rather than being cut off.
            autoSize = if (compact) TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize) else null,
        )
    }
}

/**
 * − value + control for counting reps/minutes; big targets for sweaty thumbs.
 * [less] and [more] name the − and + buttons for screen readers by what they change ("Fewer
 * push-ups", "An hour later"), since several steppers can share a screen. [text] is the value as
 * shown ("12 min", "18:00"); [spoken] is how a screen reader says it, with its unit in full where
 * [text] shortens it ("12 minutes"), again after each tap.
 * [compact] is the small version for a settings row (44dp buttons, smaller number).
 * [wide] spans the full width: buttons at the edges, the number centred between them.
 */
@Composable
fun Stepper(
    value: Int,
    onChange: (Int) -> Unit,
    less: String,
    more: String,
    modifier: Modifier = Modifier,
    min: Int = 0,
    max: Int = 999,
    step: Int = 1,
    text: String = value.toString(),
    spoken: String = text,
    compact: Boolean = false,
    wide: Boolean = false,
) {
    Row(if (wide) modifier.fillMaxWidth() else modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)) {
        StepButton("−", less, enabled = value > min, compact) { onChange((value - step).coerceAtLeast(min)) }
        Text(
            text,
            style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.displaySmall,
            color = RzColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = (if (wide) Modifier.weight(1f) else Modifier.defaultMinSize(minWidth = if (compact) 64.dp else 96.dp))
                .clearAndSetSemantics {
                    this.text = AnnotatedString(spoken)
                    liveRegion = LiveRegionMode.Polite
                },
        )
        StepButton("+", more, enabled = value < max, compact) { onChange((value + step).coerceAtMost(max)) }
    }
}

@Composable
private fun StepButton(label: String, description: String, enabled: Boolean, compact: Boolean, onClick: () -> Unit) {
    val haptics = rememberSystemHaptics()
    Box(
        Modifier
            .size(if (compact) 44.dp else 56.dp)
            .outline(StepShape)
            .clip(StepShape)
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.tick()
                onClick()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium, color = if (enabled) RzColors.Cyan else RzColors.TextFaint)
    }
}

@Composable
fun RzTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: String? = null,
    supportingTextColor: Color? = null,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    /** Overrides [numeric]'s keyboard, e.g. capitals for invite codes. */
    keyboardOptions: KeyboardOptions? = null,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        singleLine = singleLine,
        isError = isError,
        supportingText = supportingText?.let { text ->
            {
                Text(
                    text,
                    color = when {
                        isError -> RzColors.Danger
                        supportingTextColor != null -> supportingTextColor
                        else -> Color.Unspecified
                    },
                )
            }
        },
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        keyboardOptions = keyboardOptions ?: if (numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        keyboardActions = keyboardActions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = RzColors.Cyan,
            unfocusedBorderColor = RzColors.FieldEdge,
            disabledBorderColor = RzColors.Line,
            disabledTextColor = RzColors.TextPrimary,
            disabledLabelColor = RzColors.TextMuted,
            disabledSupportingTextColor = RzColors.TextMuted,
            focusedLabelColor = RzColors.Cyan,
            cursorColor = RzColors.Cyan,
        ),
    )
}

/** Simple line icons drawn directly (zero icon-font bloat). */
enum class RzIcon {
    TODAY, STATUS, PARTY, TITLES, SETTINGS, BACK, CHECK, CROSS, FLAME, MORE, INFO,
    CHEVRON, SEND, EYE, EYE_OFF, KEY, SHIELD, COPY, DOWNLOAD, UPLOAD, QR, LOCK, DEVICE, WARNING, REFRESH,
}

@Composable
fun RzIconView(icon: RzIcon, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val st = Stroke(width = s * 0.09f, cap = StrokeCap.Round)
        val roundSt = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (icon) {
            RzIcon.TODAY -> { // today's quest: a quest-marker diamond with a solid core
                val outer = Path().apply { moveTo(s * 0.5f, s * 0.08f); lineTo(s * 0.92f, s * 0.5f); lineTo(s * 0.5f, s * 0.92f); lineTo(s * 0.08f, s * 0.5f); close() }
                drawPath(outer, tint, style = Stroke(st.width, join = StrokeJoin.Round))
                val core = Path().apply { moveTo(s * 0.5f, s * 0.32f); lineTo(s * 0.68f, s * 0.5f); lineTo(s * 0.5f, s * 0.68f); lineTo(s * 0.32f, s * 0.5f); close() }
                drawPath(core, tint, style = Fill)
                drawPath(core, tint, style = Stroke(st.width * 0.6f, join = StrokeJoin.Round))
            }
            RzIcon.STATUS -> { // bars
                listOf(0.25f to 0.55f, 0.5f to 0.3f, 0.75f to 0.12f).forEach { (x, top) -> drawLine(tint, Offset(s * x, s * 0.88f), Offset(s * x, s * top), st.width, StrokeCap.Round) }
            }
            RzIcon.PARTY -> { // three Challengers: solid heads, shoulders beneath; the middle one leads
                drawCircle(tint, s * 0.125f, Offset(s * 0.5f, s * 0.3f))
                drawCircle(tint, s * 0.09f, Offset(s * 0.19f, s * 0.4f))
                drawCircle(tint, s * 0.09f, Offset(s * 0.81f, s * 0.4f))
                drawArc(tint, 195f, 150f, false, Offset(s * 0.27f, s * 0.54f), Size(s * 0.46f, s * 0.46f), style = st)
                drawArc(tint, 190f, 75f, false, Offset(s * 0.02f, s * 0.6f), Size(s * 0.34f, s * 0.34f), style = st)
                drawArc(tint, 275f, 75f, false, Offset(s * 0.64f, s * 0.6f), Size(s * 0.34f, s * 0.34f), style = st)
            }
            RzIcon.TITLES -> { // a crown with jewelled tips, on its band
                val crown = Path().apply {
                    moveTo(s * 0.16f, s * 0.7f); lineTo(s * 0.18f, s * 0.32f); lineTo(s * 0.36f, s * 0.5f)
                    lineTo(s * 0.5f, s * 0.24f); lineTo(s * 0.64f, s * 0.5f); lineTo(s * 0.82f, s * 0.32f)
                    lineTo(s * 0.84f, s * 0.7f); close()
                }
                drawPath(crown, tint, style = Stroke(st.width, join = StrokeJoin.Round))
                listOf(0.18f to 0.24f, 0.5f to 0.15f, 0.82f to 0.24f).forEach { (x, y) -> drawCircle(tint, s * 0.06f, Offset(s * x, s * y)) }
                drawLine(tint, Offset(s * 0.2f, s * 0.84f), Offset(s * 0.8f, s * 0.84f), st.width, StrokeCap.Round)
            }
            RzIcon.SETTINGS -> { // a rounded gear: eight teeth around a hub
                val gear = Path()
                val c = s / 2
                val teeth = 8
                for (i in 0 until teeth) {
                    val a = Math.toRadians(i * 360.0 / teeth - 90.0)
                    val w = Math.toRadians(11.0)
                    fun pt(angle: Double, r: Float) = Offset(c + (cos(angle) * r * s).toFloat(), c + (sin(angle) * r * s).toFloat())
                    val p1 = pt(a - w * 1.5, 0.31f); val p2 = pt(a - w * 0.8, 0.43f)
                    val p3 = pt(a + w * 0.8, 0.43f); val p4 = pt(a + w * 1.5, 0.31f)
                    if (i == 0) gear.moveTo(p1.x, p1.y) else gear.lineTo(p1.x, p1.y)
                    gear.lineTo(p2.x, p2.y); gear.lineTo(p3.x, p3.y); gear.lineTo(p4.x, p4.y)
                }
                gear.close()
                drawPath(gear, tint, style = Stroke(st.width * 0.9f, join = StrokeJoin.Round))
                drawCircle(tint, s * 0.12f, Offset(c, c), style = Stroke(st.width * 0.9f))
            }
            RzIcon.BACK -> drawPath(Path().apply { moveTo(s * 0.62f, s * 0.2f); lineTo(s * 0.32f, s / 2); lineTo(s * 0.62f, s * 0.8f) }, tint, style = st)
            RzIcon.MORE -> listOf(0.22f, 0.5f, 0.78f).forEach { y -> drawCircle(tint, s * 0.08f, Offset(s / 2, s * y)) }
            RzIcon.INFO -> {
                drawCircle(tint, s * 0.42f, Offset(s / 2, s / 2), style = Stroke(s * 0.075f))
                drawCircle(tint, s * 0.065f, Offset(s / 2, s * 0.3f))
                drawLine(tint, Offset(s / 2, s * 0.46f), Offset(s / 2, s * 0.72f), s * 0.1f, StrokeCap.Round)
            }
            RzIcon.CHEVRON -> drawPath(
                Path().apply { moveTo(s * 0.38f, s * 0.22f); lineTo(s * 0.64f, s * 0.5f); lineTo(s * 0.38f, s * 0.78f) },
                tint,
                style = roundSt,
            )
            RzIcon.SEND -> drawPath(
                Path().apply {
                    moveTo(s * 0.5f, s * 0.8f); lineTo(s * 0.5f, s * 0.22f)
                    moveTo(s * 0.26f, s * 0.44f); lineTo(s * 0.5f, s * 0.2f); lineTo(s * 0.74f, s * 0.44f)
                },
                tint,
                style = roundSt,
            )
            RzIcon.EYE, RzIcon.EYE_OFF -> {
                val eye = Path().apply {
                    moveTo(s * 0.08f, s * 0.5f)
                    quadraticTo(s * 0.5f, s * 0.12f, s * 0.92f, s * 0.5f)
                    quadraticTo(s * 0.5f, s * 0.88f, s * 0.08f, s * 0.5f)
                    close()
                }
                drawPath(eye, tint, style = roundSt)
                drawCircle(tint, s * 0.12f, Offset(s * 0.5f, s * 0.5f), style = roundSt)
                if (icon == RzIcon.EYE_OFF) {
                    drawLine(tint, Offset(s * 0.18f, s * 0.18f), Offset(s * 0.82f, s * 0.82f), st.width * 0.9f, StrokeCap.Round)
                }
            }
            RzIcon.CHECK -> drawPath(Path().apply { moveTo(s * 0.2f, s * 0.52f); lineTo(s * 0.42f, s * 0.74f); lineTo(s * 0.82f, s * 0.28f) }, tint, style = st)
            RzIcon.CROSS -> {
                drawLine(tint, Offset(s * 0.24f, s * 0.24f), Offset(s * 0.76f, s * 0.76f), st.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.76f, s * 0.24f), Offset(s * 0.24f, s * 0.76f), st.width, StrokeCap.Round)
            }
            RzIcon.KEY -> {
                drawCircle(tint, s * 0.22f, Offset(s * 0.3f, s * 0.5f), style = roundSt)
                drawLine(tint, Offset(s * 0.52f, s * 0.5f), Offset(s * 0.9f, s * 0.5f), st.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.74f, s * 0.5f), Offset(s * 0.74f, s * 0.68f), st.width, StrokeCap.Round)
                drawLine(tint, Offset(s * 0.88f, s * 0.5f), Offset(s * 0.88f, s * 0.65f), st.width, StrokeCap.Round)
            }
            RzIcon.SHIELD -> {
                val shield = Path().apply {
                    moveTo(s * 0.5f, s * 0.1f)
                    lineTo(s * 0.84f, s * 0.24f)
                    lineTo(s * 0.84f, s * 0.5f)
                    cubicTo(s * 0.84f, s * 0.72f, s * 0.68f, s * 0.85f, s * 0.5f, s * 0.92f)
                    cubicTo(s * 0.32f, s * 0.85f, s * 0.16f, s * 0.72f, s * 0.16f, s * 0.5f)
                    lineTo(s * 0.16f, s * 0.24f)
                    close()
                }
                drawPath(shield, tint, style = roundSt)
                drawPath(Path().apply { moveTo(s * 0.36f, s * 0.51f); lineTo(s * 0.46f, s * 0.61f); lineTo(s * 0.65f, s * 0.41f) }, tint, style = roundSt)
            }
            RzIcon.COPY -> {
                drawRoundRect(tint, Offset(s * 0.34f, s * 0.32f), Size(s * 0.48f, s * 0.54f), androidx.compose.ui.geometry.CornerRadius(s * 0.08f), style = roundSt)
                drawPath(
                    Path().apply {
                        moveTo(s * 0.64f, s * 0.22f); lineTo(s * 0.64f, s * 0.14f)
                        lineTo(s * 0.18f, s * 0.14f); lineTo(s * 0.18f, s * 0.68f); lineTo(s * 0.26f, s * 0.68f)
                    },
                    tint,
                    style = roundSt,
                )
            }
            RzIcon.DOWNLOAD -> {
                drawLine(tint, Offset(s * 0.5f, s * 0.16f), Offset(s * 0.5f, s * 0.64f), st.width, StrokeCap.Round)
                drawPath(Path().apply { moveTo(s * 0.3f, s * 0.46f); lineTo(s * 0.5f, s * 0.66f); lineTo(s * 0.7f, s * 0.46f) }, tint, style = roundSt)
                drawPath(Path().apply { moveTo(s * 0.18f, s * 0.72f); lineTo(s * 0.18f, s * 0.84f); lineTo(s * 0.82f, s * 0.84f); lineTo(s * 0.82f, s * 0.72f) }, tint, style = roundSt)
            }
            RzIcon.UPLOAD -> {
                drawLine(tint, Offset(s * 0.5f, s * 0.66f), Offset(s * 0.5f, s * 0.18f), st.width, StrokeCap.Round)
                drawPath(Path().apply { moveTo(s * 0.3f, s * 0.36f); lineTo(s * 0.5f, s * 0.16f); lineTo(s * 0.7f, s * 0.36f) }, tint, style = roundSt)
                drawPath(Path().apply { moveTo(s * 0.18f, s * 0.72f); lineTo(s * 0.18f, s * 0.84f); lineTo(s * 0.82f, s * 0.84f); lineTo(s * 0.82f, s * 0.72f) }, tint, style = roundSt)
            }
            RzIcon.QR -> {
                val r = androidx.compose.ui.geometry.CornerRadius(s * 0.04f)
                drawRoundRect(tint, Offset(s * 0.14f, s * 0.14f), Size(s * 0.28f, s * 0.28f), r, style = roundSt)
                drawRoundRect(tint, Offset(s * 0.58f, s * 0.14f), Size(s * 0.28f, s * 0.28f), r, style = roundSt)
                drawRoundRect(tint, Offset(s * 0.14f, s * 0.58f), Size(s * 0.28f, s * 0.28f), r, style = roundSt)
                drawRect(tint, Offset(s * 0.58f, s * 0.58f), Size(s * 0.12f, s * 0.12f))
                drawRect(tint, Offset(s * 0.74f, s * 0.74f), Size(s * 0.12f, s * 0.12f))
                drawRect(tint, Offset(s * 0.74f, s * 0.58f), Size(s * 0.12f, s * 0.06f))
                drawRect(tint, Offset(s * 0.58f, s * 0.74f), Size(s * 0.06f, s * 0.12f))
            }
            RzIcon.LOCK -> {
                drawRoundRect(tint, Offset(s * 0.2f, s * 0.44f), Size(s * 0.6f, s * 0.42f), androidx.compose.ui.geometry.CornerRadius(s * 0.09f), style = roundSt)
                drawArc(tint, 180f, 180f, false, Offset(s * 0.31f, s * 0.16f), Size(s * 0.38f, s * 0.46f), style = roundSt)
                drawCircle(tint, s * 0.06f, Offset(s * 0.5f, s * 0.64f))
            }
            RzIcon.DEVICE -> {
                drawRoundRect(tint, Offset(s * 0.26f, s * 0.12f), Size(s * 0.48f, s * 0.76f), androidx.compose.ui.geometry.CornerRadius(s * 0.08f), style = roundSt)
                drawCircle(tint, s * 0.04f, Offset(s * 0.5f, s * 0.74f))
            }
            RzIcon.WARNING -> {
                val tri = Path().apply { moveTo(s * 0.5f, s * 0.14f); lineTo(s * 0.88f, s * 0.84f); lineTo(s * 0.12f, s * 0.84f); close() }
                drawPath(tri, tint, style = roundSt)
                drawLine(tint, Offset(s * 0.5f, s * 0.4f), Offset(s * 0.5f, s * 0.62f), st.width, StrokeCap.Round)
                drawCircle(tint, s * 0.045f, Offset(s * 0.5f, s * 0.74f))
            }
            RzIcon.REFRESH -> {
                drawArc(tint, -40f, 260f, false, Offset(s * 0.16f, s * 0.16f), Size(s * 0.68f, s * 0.68f), style = roundSt)
                drawPath(Path().apply { moveTo(s * 0.64f, s * 0.12f); lineTo(s * 0.82f, s * 0.28f); lineTo(s * 0.62f, s * 0.36f) }, tint, style = roundSt)
            }
            RzIcon.FLAME -> {
                val p = Path().apply {
                    moveTo(s * 0.5f, s * 0.08f)
                    cubicTo(s * 0.62f, s * 0.3f, s * 0.82f, s * 0.42f, s * 0.8f, s * 0.64f)
                    cubicTo(s * 0.78f, s * 0.82f, s * 0.64f, s * 0.92f, s * 0.5f, s * 0.92f)
                    cubicTo(s * 0.36f, s * 0.92f, s * 0.22f, s * 0.82f, s * 0.2f, s * 0.64f)
                    cubicTo(s * 0.19f, s * 0.5f, s * 0.28f, s * 0.4f, s * 0.36f, s * 0.34f)
                    cubicTo(s * 0.36f, s * 0.44f, s * 0.4f, s * 0.5f, s * 0.46f, s * 0.52f)
                    cubicTo(s * 0.44f, s * 0.36f, s * 0.46f, s * 0.2f, s * 0.5f, s * 0.08f)
                    close()
                }
                drawPath(p, tint)
            }
        }
    }
}

/** Countdown ring for rest timers and timed holds. [spoken] is what a screen reader says instead of [label] ("36 seconds" for "36s"). */
@Composable
fun TimerRing(fraction: Float, label: String, modifier: Modifier = Modifier, size: Dp = 160.dp, spoken: String? = null) {
    Box(modifier.size(size).then(if (spoken != null) Modifier.clearAndSetSemantics { text = AnnotatedString(spoken) } else Modifier), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = 10.dp.toPx()
            drawArc(RzColors.Track, 0f, 360f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w))
            drawArc(
                androidx.compose.ui.graphics.Brush.sweepGradient(listOf(RzColors.Cyan, RzColors.Azure, RzColors.Cyan)),
                -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w),
                style = Stroke(w, cap = StrokeCap.Round),
            )
        }
        Text(label, style = MaterialTheme.typography.headlineMedium, color = RzColors.TextPrimary)
    }
}
