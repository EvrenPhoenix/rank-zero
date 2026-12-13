package app.rankzero.android.feature.intro

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.R as DsR
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.reducedMotion
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.component.tapAnywhere
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.coroutines.delay

/**
 * The System's daily question, the first time the app comes to the front each day: one window,
 * today's date in its corner, "Ready for the new day?" typed out, then No / Yes (under a second;
 * tap anywhere to skip the typing). Home is already loading beneath it.
 * - Yes: [onYes]; the window fades away and Home is there.
 * - No (or Back): "Understood. Come back when you're ready." types out, then [onClose] closes the
 *   app, like No on the first-launch notice. The next open asks again.
 * [declined] is for screenshots and tests.
 */
@Composable
fun DayStartPrompt(date: String, onYes: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, declined: Boolean = false) {
    val question = stringResource(DsR.string.system_day_start_question)
    val goodbye = stringResource(DsR.string.system_day_start_declined)
    val systemTerm = stringResource(DsR.string.term_system)
    val type = MaterialTheme.typography
    val instant = reducedMotion()

    var answeredNo by rememberSaveable { mutableStateOf(declined) }
    var skipped by rememberSaveable { mutableStateOf(declined) }
    val writer = remember { Typewriter(listOf(question)) }
    val farewell = remember { Typewriter(listOf(goodbye)) }
    var choicesShown by remember { mutableStateOf(false) }

    LaunchedEffect(skipped) {
        if (skipped || instant) {
            writer.finish()
            choicesShown = true
            return@LaunchedEffect
        }
        delay(SWAP_MS.toLong()) // the window eases in first
        writer.play { PromptTimings.DAILY_CHAR }
        delay(PromptTimings.CHOICES_AFTER)
        choicesShown = true
    }
    LaunchedEffect(answeredNo) {
        if (answeredNo) {
            if (instant) farewell.finish() else farewell.play { PromptTimings.FAREWELL_CHAR }
            delay(PromptTimings.FAREWELL_HOLD)
            onClose()
        }
    }
    BackHandler(enabled = !answeredNo) { answeredNo = true }

    Box(
        modifier
            .fillMaxSize()
            .systemBackdrop()
            .testTag("day-start")
            // Touch only: skips the typing. Screen readers hear each line and button on its own.
            .tapAnywhere { skipped = true }
            .semantics { paneTitle = systemTerm }
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        SystemWindow(label = stringResource(DsR.string.term_system), code = date, emphasis = true, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.system_day_start_line), style = type.bodyMedium, color = RzColors.TextMuted)
            ReservedSlot(listOf(question to type.headlineMedium, goodbye to type.bodyLarge), Modifier.fillMaxWidth()) {
                Crossfade(answeredNo, animationSpec = tween(SWAP_MS), label = "day-start-answer") { no ->
                    if (no) {
                        TypedLine(farewell, 0, goodbye, type.bodyLarge, RzColors.TextMuted)
                    } else {
                        TypedLine(writer, 0, question, type.headlineMedium, RzColors.TextPrimary)
                    }
                }
            }
            Choices(shown = choicesShown && !answeredNo, instant = instant, onNo = { answeredNo = true }, onYes = onYes, onHiddenTap = { skipped = true })
        }
    }
}
