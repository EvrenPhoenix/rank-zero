package app.rankzero.android.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.rankzero.android.R
import app.rankzero.android.feature.auth.AuthFlowScreen
import app.rankzero.android.feature.auth.BiometricLockGate
import app.rankzero.android.feature.auth.RecoveryKeyScreen
import app.rankzero.android.feature.awakening.AwakeningScreen
import app.rankzero.android.feature.celebration.CelebrationOverlay
import app.rankzero.android.feature.checkin.CheckinScreen
import app.rankzero.android.feature.exercise.ExerciseScreen
import app.rankzero.android.feature.intro.DayStartPrompt
import app.rankzero.android.feature.intro.IntroScreen
import app.rankzero.android.feature.onboarding.OnboardingScreen
import app.rankzero.android.feature.party.PartyChatScreen
import app.rankzero.android.feature.party.PartyScreen
import app.rankzero.android.feature.settings.SettingsScreen
import app.rankzero.android.feature.status.StatusScreen
import app.rankzero.android.feature.titles.TitlesScreen
import app.rankzero.android.feature.today.TodayScreen
import app.rankzero.android.ui.friendlyDate
import app.rankzero.android.ui.systemLine
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.SystemStatus
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.serialization.Serializable

/** The five main sections, side by side in one pager (Today, Status, Party, Titles, Settings). */
@Serializable data object TabsRoute
@Serializable data object PartyChatRoute
@Serializable data class ExerciseRoute(val date: String, val position: Int)
@Serializable data class CheckinRoute(val date: String)

@Composable
fun RankZeroRoot(vm: RootViewModel = hiltViewModel()) {
    val destination by vm.destination.collectAsStateWithLifecycle()
    val celebration by vm.celebration.collectAsStateWithLifecycle()
    val askDayStart by vm.askDayStart.collectAsStateWithLifecycle()
    val day by vm.day.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val recoveryKey by vm.pendingRecoveryKey.collectAsStateWithLifecycle()
    val recoveryOnboarding by vm.pendingRecoveryIsOnboarding.collectAsStateWithLifecycle()
    val currentUsername by vm.currentUsername.collectAsStateWithLifecycle()
    var introSeen by rememberSaveable { mutableStateOf(false) }
    val activity = LocalActivity.current
    val close: () -> Unit = { activity?.finishAndRemoveTask() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { vm.onForeground() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onBackground() }
    val dayStartPending = destination == Destination.MAIN && askDayStart == null
    val dayStartShown = destination == Destination.MAIN && askDayStart == true

    val showLock = locked && destination != Destination.SIGNED_OUT && destination != Destination.RECOVERY_KEY
    val covered = dayStartShown || celebration != null || showLock

    Box(Modifier.fillMaxSize().systemBackdrop()) {
        Box(Modifier.fillMaxSize().then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)) {
            when (destination) {
                Destination.LOADING -> BootScreen()
                Destination.SIGNED_OUT ->
                    if (!introSeen) IntroScreen(onAccept = vm::acceptDay, onBegin = { introSeen = true }, onClose = close) else AuthFlowScreen()
                Destination.RECOVERY_KEY -> recoveryKey?.let { key ->
                    RecoveryKeyScreen(
                        formattedKey = key,
                        username = currentUsername,
                        isOnboarding = recoveryOnboarding,
                        onContinue = vm::confirmRecoveryKeySaved,
                    )
                } ?: BootScreen()
                Destination.OFFLINE_SETUP -> OfflineSetup(onRetry = vm::reload)
                Destination.ONBOARDING -> OnboardingScreen()
                Destination.AWAKENING -> AwakeningScreen()
                Destination.MAIN -> if (dayStartPending) BootScreen() else MainScaffold()
            }
        }
        AnimatedVisibility(dayStartShown, enter = EnterTransition.None, exit = fadeOut(tween(DAY_START_FADE_MS))) {
            DayStartPrompt(date = friendlyDate(day.toString()), onYes = vm::acceptDay, onClose = close)
        }
        if (!dayStartShown && !showLock) celebration?.let { CelebrationOverlay(it, onDismiss = { vm.dismissCelebration(it.id) }, onEquipTitle = vm::equipTitle) }
        if (showLock) {
            BiometricLockGate(onUnlocked = vm::unlockApp)
        }
    }
}

private const val DAY_START_FADE_MS = 200

/** Shown while the session and profile load: the mark, a status readout and a scanning bar. */
@Composable
private fun BootScreen() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.size(120.dp))
        SystemStatus(systemLine("hud_boot"), RzColors.Cyan, pulsing = true, modifier = Modifier.padding(top = 8.dp))
        LinearProgressIndicator(
            Modifier.padding(top = 16.dp).width(160.dp).height(2.dp),
            color = RzColors.Cyan,
            trackColor = RzColors.Line,
        )
    }
}

@Composable
private fun OfflineSetup(onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.offline_banner), style = MaterialTheme.typography.bodyLarge, color = RzColors.TextPrimary)
        GlowButton(stringResource(R.string.action_retry), onClick = onRetry, modifier = Modifier.padding(top = 24.dp))
    }
}

private const val NAV_FADE_MS = 150

/**
 * A screen opened on top slides up a little into place and fades in, the one beneath settles
 * back slightly; going back, the top screen slides away. Quick, critically damped springs (no
 * overshoot), so nothing waits and nothing bounces.
 */
private val NavRise = spring(dampingRatio = 1f, stiffness = 500f, visibilityThreshold = IntOffset.VisibilityThreshold)
private val NavScale = spring(dampingRatio = 1f, stiffness = 500f, visibilityThreshold = 0.001f)
private const val NAV_RISE_DIVISOR = 14 // a fourteenth of the screen's height

@Composable
private fun MainScaffold() {
    val nav = rememberNavController()
    NavHost(
        nav,
        startDestination = TabsRoute,
        // The default 700 ms crossfade made every tab/exercise tap feel slow: everything here settles in about 250 ms.
        enterTransition = { fadeIn(tween(NAV_FADE_MS)) + slideInVertically(NavRise) { it / NAV_RISE_DIVISOR } },
        exitTransition = { fadeOut(tween(NAV_FADE_MS)) + scaleOut(NavScale, targetScale = 0.97f) },
        popEnterTransition = { fadeIn(tween(NAV_FADE_MS)) + scaleIn(NavScale, initialScale = 0.97f) },
        popExitTransition = { fadeOut(tween(NAV_FADE_MS)) + slideOutVertically(NavRise) { it / NAV_RISE_DIVISOR } },
    ) {
        composable<TabsRoute> {
            MainTabs(
                onOpenExercise = { date, pos -> nav.navigate(ExerciseRoute(date, pos)) },
                onCheckin = { date -> nav.navigate(CheckinRoute(date)) },
                onOpenChat = { nav.navigate(PartyChatRoute) },
            )
        }
        composable<PartyChatRoute> { PartyChatScreen(onBack = { nav.popBackStack() }) }
        composable<ExerciseRoute> { e ->
            val r = e.toRoute<ExerciseRoute>()
            ExerciseScreen(
                date = r.date,
                position = r.position,
                onClose = { nav.popBackStack() },
                // Straight into the next exercise; Back still returns to Today, not to the finished one.
                onNext = { pos -> nav.navigate(ExerciseRoute(r.date, pos)) { popUpTo<TabsRoute>() } },
            )
        }
        composable<CheckinRoute> { e -> CheckinScreen(date = e.toRoute<CheckinRoute>().date, onDone = { nav.popBackStack() }, onBack = { nav.popBackStack() }) }
    }
}

/** Today, Status, Party, Titles and Settings as swipeable pages over the tab dock. */
@Composable
private fun MainTabs(onOpenExercise: (String, Int) -> Unit, onCheckin: (String) -> Unit, onOpenChat: () -> Unit) {
    SwipeTabs { page ->
        when (page) {
            0 -> TodayScreen(onOpenExercise = onOpenExercise, onCheckin = onCheckin)
            1 -> StatusScreen()
            2 -> PartyScreen(onOpenChat = onOpenChat)
            3 -> TitlesScreen()
            else -> SettingsScreen()
        }
    }
}
