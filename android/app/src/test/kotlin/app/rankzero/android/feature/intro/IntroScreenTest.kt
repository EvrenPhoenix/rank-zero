package app.rankzero.android.feature.intro

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.rankzero.core.designsystem.theme.RankZeroTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IntroScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `sequence plays to the Begin button`() {
        compose.setContent { RankZeroTheme { IntroScreen(onBegin = {}) } }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(10_000)
        compose.onNodeWithContentDescription("You have been chosen.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Prove what you are.").assertIsDisplayed()
        compose.onNodeWithText("Begin Awakening").assertIsDisplayed()
    }

    @Test
    fun `tap skips to the end and Begin calls back`() {
        var begun = false
        compose.setContent { RankZeroTheme { IntroScreen(onBegin = { begun = true }) } }
        compose.onNodeWithTag("intro").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Begin Awakening").assertIsDisplayed().performClick()
        assertThat(begun).isTrue()
    }
}
