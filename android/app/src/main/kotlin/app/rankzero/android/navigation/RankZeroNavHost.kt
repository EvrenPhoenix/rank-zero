package app.rankzero.android.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.rankzero.android.feature.home.HomeScreen
import app.rankzero.android.feature.intro.IntroScreen
import kotlinx.serialization.Serializable

@Serializable
data object IntroRoute

@Serializable
data object HomeRoute

@Composable
fun RankZeroNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = IntroRoute) {
        composable<IntroRoute> {
            IntroScreen(onBegin = {
                nav.navigate(HomeRoute) { popUpTo(IntroRoute) { inclusive = true } }
            })
        }
        composable<HomeRoute> {
            HomeScreen(onReplayIntro = {
                nav.navigate(IntroRoute) { popUpTo(HomeRoute) { inclusive = true } }
            })
        }
    }
}
