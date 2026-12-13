package app.rankzero.android.feature.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.R as DsR
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.designsystem.theme.RzMotion
import kotlinx.coroutines.delay

/**
 * Timings (ms) for the System's prompts: the first-launch notice and the daily "Ready for the new
 * day?". Headlines type at a reading pace, secondary lines faster; Yes / No arrive just after the
 * question, so the daily prompt is answerable in under a second. Exposed for tests.
 */
internal object PromptTimings {
    const val INTRO_DARK = 450L // black before the first window opens
    const val HEADLINE_CHAR = 30L
    const val BODY_CHAR = 14L
    const val QUESTION_CHAR = 28L
    const val DAILY_CHAR = 22L
    const val BETWEEN_LINES = 240L
    const val CHOICES_AFTER = 140L // after the question, before Yes / No
    const val FAREWELL_CHAR = 18L
    const val FAREWELL_HOLD = 600L // the last line stays this long before the app closes
}

/**
 * Lines that type out one after another. [typed] counts characters across all of them, so one
 * number drives the whole window; each line reads only its own share (see [TypedLine]).
 */
@Stable
internal class Typewriter(private val lines: List<String>) {
    private val starts = lines.runningFold(0) { at, line -> at + line.length }
    var typed by mutableIntStateOf(0)
        private set

    val done: Boolean get() = typed >= starts.last()

    fun shown(line: Int): Int = (typed - starts[line]).coerceIn(0, lines[line].length)

    fun finish() {
        typed = starts.last()
    }

    /** Types every line, [charDelay] per character of line i, with a short pause between lines. */
    suspend fun play(charDelay: (line: Int) -> Long) {
        for (i in lines.indices) {
            if (i > 0) delay(PromptTimings.BETWEEN_LINES)
            while (typed < starts[i + 1]) {
                delay(charDelay(i))
                typed++
            }
        }
    }
}

/**
 * One System line typing itself out. The whole line is laid out from the start (invisibly), so
 * the window never grows or reflows while it types; a thin caret leads the text. Only this line
 * recomposes as it types. Screen readers get the whole line at once.
 */
@Composable
internal fun TypedLine(writer: Typewriter, line: Int, text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val shown by remember(writer, line) { derivedStateOf { writer.shown(line) } }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }) { // the whole line at once
        Text(
            text,
            style = style,
            color = Color.Transparent,
            onTextLayout = { layout = it },
            modifier = Modifier.drawWithContent {
                val n = shown
                val l = layout
                if (l != null && n in 1 until text.length) {
                    val r = l.getCursorRect(n)
                    drawRect(RzColors.Cyan, Offset(r.left + 1.dp.toPx(), r.top + r.height * 0.14f), Size(2.dp.toPx(), r.height * 0.72f))
                }
            },
        )
        Text(if (shown >= text.length) text else text.substring(0, shown), style = style, color = color)
    }
}

/**
 * A slot that always takes the size of its tallest possible text ([reserve]), so swapping the
 * question for an answer never moves the window.
 */
@Composable
internal fun ReservedSlot(reserve: List<Pair<String, TextStyle>>, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier) {
        reserve.forEach { (text, style) -> Text(text, style = style, color = Color.Transparent, modifier = Modifier.clearAndSetSemantics { }) }
        content()
    }
}

/**
 * No / Yes, side by side (the answer the System hopes for on the right, as the primary). They are
 * laid out from the start, so the window keeps its size, and fade up into place when [shown];
 * until then they can't be answered or reached by a screen reader, and a tap on them counts as a
 * tap on the screen ([onHiddenTap], which skips the typing).
 */
@Composable
internal fun Choices(shown: Boolean, instant: Boolean, onNo: () -> Unit, onYes: () -> Unit, onHiddenTap: () -> Unit, modifier: Modifier = Modifier) {
    val reveal = remember { Animatable(if (shown && instant) 1f else 0f) }
    LaunchedEffect(shown) {
        val target = if (shown) 1f else 0f
        if (instant) reveal.snapTo(target) else reveal.animateTo(target, RzMotion.enter)
    }
    Row(
        modifier
            .padding(top = 4.dp) // a breath between the question and the answers
            .fillMaxWidth()
            .graphicsLayer {
                alpha = reveal.value
                translationY = (1f - reveal.value) * 6.dp.toPx()
            }
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics { }),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LineButton(stringResource(DsR.string.system_choice_no), onClick = { if (shown) onNo() else onHiddenTap() }, modifier = Modifier.weight(1f))
        GlowButton(stringResource(DsR.string.system_choice_yes), onClick = { if (shown) onYes() else onHiddenTap() }, modifier = Modifier.weight(1f))
    }
}
