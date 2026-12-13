package app.rankzero.android.feature.intro

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.R as DsR
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.reducedMotion
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.coroutines.delay

/** Where the first-launch notice stands. */
enum class IntroPhase { ASKING, ACCEPTED, DECLINED }

/** How long a slot takes to swap its content (question → answer, Yes / No → Begin). */
internal const val SWAP_MS = 220

/**
 * The first thing a new Challenger sees: darkness, then one System window types out its notice
 * and asks "Do you accept?".
 * - Yes: the window answers "Accepted." and offers Begin Awakening ([onAccept] now, [onBegin] on tap).
 * - No (or Back): "Understood. The offer stands." types out, then [onClose] closes the app.
 * Tap anywhere to skip the typing. [initialPhase] is for screenshots and tests.
 */
@Composable
fun IntroScreen(
    onAccept: () -> Unit,
    onBegin: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialPhase: IntroPhase = IntroPhase.ASKING,
) {
    val line1 = stringResource(DsR.string.system_intro_line_1)
    val line2 = stringResource(DsR.string.system_intro_line_2)
    val question = stringResource(DsR.string.system_intro_question)
    val accepted = stringResource(DsR.string.system_intro_accepted)
    val declined = stringResource(DsR.string.system_intro_declined)
    val type = MaterialTheme.typography
    val instant = reducedMotion()

    var phase by rememberSaveable { mutableStateOf(initialPhase) }
    var skipped by rememberSaveable { mutableStateOf(initialPhase != IntroPhase.ASKING) }
    val writer = remember { Typewriter(listOf(line1, line2, question)) }
    val farewell = remember { Typewriter(listOf(declined)) }
    var windowShown by remember { mutableStateOf(false) }
    var choicesShown by remember { mutableStateOf(false) }

    LaunchedEffect(skipped) {
        if (skipped || instant) {
            windowShown = true
            writer.finish()
            choicesShown = true
            return@LaunchedEffect
        }
        delay(PromptTimings.INTRO_DARK)
        windowShown = true
        delay(SWAP_MS.toLong()) // let the window settle before it speaks
        writer.play { line ->
            when (line) {
                0 -> PromptTimings.HEADLINE_CHAR
                1 -> PromptTimings.BODY_CHAR
                else -> PromptTimings.QUESTION_CHAR
            }
        }
        delay(PromptTimings.CHOICES_AFTER)
        choicesShown = true
    }
    LaunchedEffect(phase) {
        if (phase == IntroPhase.DECLINED) {
            if (instant) farewell.finish() else farewell.play { PromptTimings.FAREWELL_CHAR }
            delay(PromptTimings.FAREWELL_HOLD)
            onClose()
        }
    }
    BackHandler(enabled = phase == IntroPhase.ASKING && choicesShown) { phase = IntroPhase.DECLINED }

    Box(
        modifier
            .fillMaxSize()
            .systemBackdrop()
            .testTag("intro")
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { skipped = true }
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (windowShown) {
            SystemWindow(label = stringResource(DsR.string.term_system), emphasis = true, modifier = Modifier.fillMaxWidth()) {
                TypedLine(writer, 0, line1, type.headlineMedium, RzColors.TextPrimary)
                TypedLine(writer, 1, line2, type.bodyLarge, RzColors.TextMuted)
                Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(RzColors.Line))
                ReservedSlot(listOf(question to type.titleLarge, accepted to type.titleLarge, declined to type.bodyLarge), Modifier.fillMaxWidth()) {
                    Crossfade(phase, animationSpec = tween(SWAP_MS), label = "intro-answer") { p ->
                        when (p) {
                            IntroPhase.ASKING -> TypedLine(writer, 2, question, type.titleLarge, RzColors.Cyan)
                            IntroPhase.ACCEPTED -> Text(accepted, style = type.titleLarge, color = RzColors.Cyan)
                            IntroPhase.DECLINED -> TypedLine(farewell, 0, declined, type.bodyLarge, RzColors.TextMuted)
                        }
                    }
                }
                Crossfade(phase == IntroPhase.ACCEPTED, animationSpec = tween(SWAP_MS), label = "intro-action") { begin ->
                    if (begin) {
                        GlowButton(stringResource(DsR.string.system_intro_begin), onClick = onBegin, modifier = Modifier.fillMaxWidth())
                    } else {
                        Choices(
                            shown = choicesShown && phase == IntroPhase.ASKING,
                            instant = instant,
                            onNo = { phase = IntroPhase.DECLINED },
                            onYes = {
                                phase = IntroPhase.ACCEPTED
                                onAccept()
                            },
                            onHiddenTap = { skipped = true },
                        )
                    }
                }
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val hint = if (choicesShown) stringResource(DsR.string.term_tagline) else stringResource(R.string.intro_skip_hint)
            Text(hint, style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint, textAlign = TextAlign.Center)
        }
    }
}
