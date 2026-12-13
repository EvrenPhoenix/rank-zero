package app.rankzero.android.feature.intro

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.R as DsR
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.coroutines.delay

/** Timings for the intro sequence (ms). Exposed for tests. */
internal object IntroTimings {
    const val BLACKOUT = 700L
    const val WINDOW_OPEN = 450
    const val PER_CHAR = 45L
    const val BETWEEN_LINES = 450L
}

/**
 * Awakening intro: black screen -> System window opens -> two lines type out
 * -> "Begin Awakening". Tap anywhere to skip straight to the end.
 */
@Composable
fun IntroScreen(onBegin: () -> Unit, modifier: Modifier = Modifier) {
    val line1 = stringResource(DsR.string.system_intro_line_1)
    val line2 = stringResource(DsR.string.system_intro_line_2)

    var skipped by rememberSaveable { mutableStateOf(false) }
    var windowVisible by remember { mutableStateOf(false) }
    var typed1 by remember { mutableIntStateOf(0) }
    var typed2 by remember { mutableIntStateOf(0) }
    var showButton by remember { mutableStateOf(false) }
    val open = remember { Animatable(0f) }

    LaunchedEffect(skipped) {
        if (skipped) {
            windowVisible = true; typed1 = line1.length; typed2 = line2.length; showButton = true
            open.snapTo(1f)
            return@LaunchedEffect
        }
        delay(IntroTimings.BLACKOUT)
        windowVisible = true
        open.animateTo(1f, tween(IntroTimings.WINDOW_OPEN, easing = FastOutSlowInEasing))
        for (i in 1..line1.length) { typed1 = i; delay(IntroTimings.PER_CHAR) }
        delay(IntroTimings.BETWEEN_LINES)
        for (i in 1..line2.length) { typed2 = i; delay(IntroTimings.PER_CHAR) }
        delay(IntroTimings.BETWEEN_LINES)
        showButton = true
    }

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
        if (windowVisible) {
            SystemWindow(
                label = stringResource(DsR.string.term_system),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleY = open.value
                        alpha = open.value
                    },
            ) {
                // Screen readers get the full line, not the typewriter fragments.
                Text(
                    text = line1.take(typed1),
                    style = MaterialTheme.typography.headlineMedium,
                    color = RzColors.TextPrimary,
                    modifier = Modifier.semantics { contentDescription = line1 },
                )
                Text(
                    text = line2.take(typed2),
                    style = MaterialTheme.typography.headlineMedium,
                    color = RzColors.Cyan,
                    modifier = Modifier.semantics { contentDescription = line2 },
                )
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AnimatedVisibility(visible = showButton, enter = fadeIn(tween(600))) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    GlowButton(text = stringResource(DsR.string.system_intro_begin), onClick = onBegin, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(DsR.string.term_tagline),
                        style = MaterialTheme.typography.labelSmall,
                        color = RzColors.TextFaint,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (!showButton) {
                Text(stringResource(R.string.intro_skip_hint), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
            }
        }
    }
}
