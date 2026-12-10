package app.rankzero.android.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.rankzero.android.R
import app.rankzero.android.feature.auth.SignInScreen
import app.rankzero.android.feature.awakening.AwakeningScreen
import app.rankzero.android.feature.celebration.CelebrationOverlay
import app.rankzero.android.feature.checkin.CheckinScreen
import app.rankzero.android.feature.exercise.ExerciseScreen
import app.rankzero.android.feature.intro.IntroScreen
import app.rankzero.android.feature.onboarding.OnboardingScreen
import app.rankzero.android.feature.settings.SettingsScreen
import app.rankzero.android.feature.status.StatusScreen
import app.rankzero.android.feature.titles.TitlesScreen
import app.rankzero.android.feature.today.TodayScreen
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.serialization.Serializable

@Serializable data object TodayRoute
@Serializable data object StatusRoute
@Serializable data object TitlesRoute
@Serializable data object SettingsRoute
@Serializable data class ExerciseRoute(val date: String, val position: Int)
@Serializable data class CheckinRoute(val date: String)

@Composable
fun RankZeroRoot(vm: RootViewModel = hiltViewModel()) {
    val destination by vm.destination.collectAsStateWithLifecycle()
    val celebration by vm.celebration.collectAsStateWithLifecycle()
    var introSeen by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(RzColors.Void)) {
        when (destination) {
            Destination.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RzColors.Cyan) }
            Destination.SIGNED_OUT -> if (!introSeen) IntroScreen(onBegin = { introSeen = true }) else SignInScreen()
            Destination.OFFLINE_SETUP -> OfflineSetup(onRetry = vm::reload)
            Destination.ONBOARDING -> OnboardingScreen()
            Destination.AWAKENING -> AwakeningScreen()
            Destination.MAIN -> MainScaffold()
        }
        celebration?.let { CelebrationOverlay(it, onDismiss = { vm.dismissCelebration(it.id) }) }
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

private data class Tab(val route: Any, val label: Int, val icon: RzIcon)
private val TABS = listOf(
    Tab(TodayRoute, R.string.tab_today, RzIcon.TODAY),
    Tab(StatusRoute, R.string.tab_status, RzIcon.STATUS),
    Tab(TitlesRoute, R.string.tab_titles, RzIcon.TITLES),
    Tab(SettingsRoute, R.string.tab_settings, RzIcon.SETTINGS),
)

@Composable
private fun MainScaffold() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val onTab = TABS.any { t -> entry?.destination?.hasRoute(t.route::class) == true }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            NavHost(
                nav,
                startDestination = TodayRoute,
                // The default 700 ms crossfade made every tab/exercise tap feel slow.
                enterTransition = { fadeIn(tween(NAV_FADE_MS)) },
                exitTransition = { fadeOut(tween(NAV_FADE_MS)) },
            ) {
                composable<TodayRoute> {
                    TodayScreen(
                        onOpenExercise = { date, pos -> nav.navigate(ExerciseRoute(date, pos)) },
                        onCheckin = { date -> nav.navigate(CheckinRoute(date)) },
                    )
                }
                composable<StatusRoute> { StatusScreen() }
                composable<TitlesRoute> { TitlesScreen() }
                composable<SettingsRoute> { SettingsScreen() }
                composable<ExerciseRoute> { e ->
                    val r = e.toRoute<ExerciseRoute>()
                    ExerciseScreen(date = r.date, position = r.position, onClose = { nav.popBackStack() })
                }
                composable<CheckinRoute> { e -> CheckinScreen(date = e.toRoute<CheckinRoute>().date, onDone = { nav.popBackStack() }) }
            }
        }
        if (onTab) {
            Row(
                Modifier.fillMaxWidth().background(RzColors.Abyss).navigationBarsPadding().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                TABS.forEach { tab ->
                    val selected = entry?.destination?.hasRoute(tab.route::class) == true
                    val tint = if (selected) RzColors.Cyan else RzColors.TextMuted
                    Column(
                        Modifier
                            .clickable(role = Role.Tab) {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        RzIconView(tab.icon, tint)
                        Text(stringResource(tab.label), style = MaterialTheme.typography.labelSmall, color = tint)
                    }
                }
            }
        }
    }
}
