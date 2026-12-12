package app.rankzero.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

private val ChipShape = RoundedCornerShape(percent = 50)

/** On/off switch: cyan when on, a visible outlined track with a muted thumb when off. */
@Composable
fun RzSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = RzColors.Abyss,
            checkedTrackColor = RzColors.Cyan,
            checkedBorderColor = RzColors.Cyan,
            uncheckedThumbColor = RzColors.TextMuted,
            uncheckedTrackColor = RzColors.Panel,
            uncheckedBorderColor = RzColors.Hairline,
        ),
    )
}

/** Selectable chip (multi- or single-select). 48dp min height for touch. */
@Composable
fun RzChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, role: Role = Role.Checkbox) {
    val haptics = rememberSystemHaptics()
    Box(
        modifier
            .defaultMinSize(minHeight = 44.dp)
            .border(BorderStroke(1.dp, if (selected) RzColors.Cyan else RzColors.Hairline), ChipShape)
            .background(if (selected) RzColors.Cyan.copy(alpha = 0.10f) else Color.Transparent, ChipShape)
            .clip(ChipShape)
            // Checkbox for pick-many, RadioButton for pick-one, Button for chips that act at once.
            .clickable(enabled = enabled, role = role) {
                haptics.tick()
                onClick()
            }
            .then(if (role == Role.Button) Modifier else Modifier.semantics { this.selected = selected })
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) RzColors.TextPrimary else RzColors.TextMuted)
    }
}

/** − value + control for counting reps/minutes; big targets for sweaty thumbs. */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, min: Int = 0, max: Int = 999, step: Int = 1, suffix: String = "") {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StepButton("−", "Decrease", enabled = value > min) { onChange((value - step).coerceAtLeast(min)) }
        Text(
            "$value$suffix",
            style = MaterialTheme.typography.displaySmall,
            color = RzColors.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.defaultMinSize(minWidth = 96.dp),
        )
        StepButton("+", "Increase", enabled = value < max) { onChange((value + step).coerceAtMost(max)) }
    }
}

@Composable
private fun StepButton(label: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val haptics = rememberSystemHaptics()
    Box(
        Modifier
            .size(56.dp)
            .border(BorderStroke(1.dp, RzColors.Hairline), CircleShape)
            .background(RzColors.Panel, CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button) {
                haptics.tick()
                onClick()
            }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.headlineMedium, color = if (enabled) RzColors.Cyan else RzColors.TextFaint)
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
    isError: Boolean = false,
    supportingText: String? = null,
    /** Overrides [numeric]'s keyboard, e.g. capitals for invite codes. */
    keyboardOptions: KeyboardOptions? = null,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        singleLine = singleLine,
        isError = isError,
        supportingText = supportingText?.let { { Text(it) } },
        keyboardOptions = keyboardOptions ?: if (numeric) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        keyboardActions = keyboardActions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = RzColors.Cyan,
            unfocusedBorderColor = RzColors.Hairline,
            focusedLabelColor = RzColors.Cyan,
            cursorColor = RzColors.Cyan,
        ),
    )
}

/** Simple line icons for navigation (drawn, no icon font needed). */
enum class RzIcon { TODAY, STATUS, PARTY, TITLES, SETTINGS, BACK, CHECK, FLAME, MORE }

@Composable
fun RzIconView(icon: RzIcon, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        val st = Stroke(width = s * 0.09f, cap = StrokeCap.Round)
        when (icon) {
            RzIcon.TODAY -> { // rounded square with a dot: today's page
                drawRoundRect(tint, Offset(s * 0.14f, s * 0.14f), Size(s * 0.72f, s * 0.72f), CornerRadius(s * 0.2f, s * 0.2f), style = st)
                drawCircle(tint, s * 0.09f, Offset(s / 2, s / 2))
            }
            RzIcon.STATUS -> { // bars
                listOf(0.25f to 0.55f, 0.5f to 0.3f, 0.75f to 0.12f).forEach { (x, top) -> drawLine(tint, Offset(s * x, s * 0.88f), Offset(s * x, s * top), st.width, StrokeCap.Round) }
            }
            RzIcon.PARTY -> { // two Challengers side by side: heads and shoulders
                drawCircle(tint, s * 0.12f, Offset(s * 0.36f, s * 0.32f), style = st)
                drawCircle(tint, s * 0.1f, Offset(s * 0.7f, s * 0.38f), style = st)
                drawArc(tint, 180f, 180f, false, Offset(s * 0.12f, s * 0.54f), Size(s * 0.48f, s * 0.5f), style = st)
                drawArc(tint, 200f, 140f, false, Offset(s * 0.5f, s * 0.58f), Size(s * 0.4f, s * 0.44f), style = st)
            }
            RzIcon.TITLES -> { // ring with a dot on top, like the rank badge
                drawCircle(tint, s * 0.34f, Offset(s / 2, s * 0.54f), style = st)
                drawCircle(tint, s * 0.08f, Offset(s / 2, s * 0.2f))
            }
            RzIcon.SETTINGS -> { // sliders
                listOf(0.3f to 0.35f, 0.5f to 0.7f, 0.7f to 0.45f).forEach { (y, knob) ->
                    drawLine(tint, Offset(s * 0.12f, s * y), Offset(s * 0.88f, s * y), st.width * 0.7f, StrokeCap.Round)
                    drawCircle(tint, s * 0.08f, Offset(s * knob, s * y))
                }
            }
            RzIcon.BACK -> drawPath(Path().apply { moveTo(s * 0.62f, s * 0.2f); lineTo(s * 0.32f, s / 2); lineTo(s * 0.62f, s * 0.8f) }, tint, style = st)
            RzIcon.MORE -> listOf(0.22f, 0.5f, 0.78f).forEach { y -> drawCircle(tint, s * 0.08f, Offset(s / 2, s * y)) } // options: three dots
            RzIcon.CHECK -> drawPath(Path().apply { moveTo(s * 0.2f, s * 0.52f); lineTo(s * 0.42f, s * 0.74f); lineTo(s * 0.82f, s * 0.28f) }, tint, style = st)
            RzIcon.FLAME -> { // streak: a soft, rounded flame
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

/** Countdown ring for rest timers and timed holds. */
@Composable
fun TimerRing(fraction: Float, label: String, modifier: Modifier = Modifier, size: Dp = 160.dp) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = 10.dp.toPx()
            drawArc(RzColors.Line, 0f, 360f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w))
            drawArc(
                androidx.compose.ui.graphics.Brush.sweepGradient(listOf(RzColors.Cyan, RzColors.Violet, RzColors.Cyan)),
                -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w),
                style = Stroke(w, cap = StrokeCap.Round),
            )
        }
        Text(label, style = MaterialTheme.typography.headlineMedium, color = RzColors.TextPrimary)
    }
}
