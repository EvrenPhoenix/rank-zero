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

    private var accepted = false
    private var begun = false
    private var closed = false

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            RankZeroTheme { IntroScreen(onAccept = { accepted = true }, onBegin = { begun = true }, onClose = { closed = true }) }
        }
    }

    @Test
    fun `the notice types out, then asks Yes or No`() {
        show()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Yes").assertDoesNotExist() // not before the question is asked
        compose.mainClock.advanceTimeBy(9_000)
        compose.onNodeWithContentDescription("You have been chosen to become a Challenger.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Do you accept?").assertIsDisplayed()
        compose.onNodeWithText("Yes").assertIsDisplayed()
        compose.onNodeWithText("No").assertIsDisplayed()
    }

    @Test
    fun `a tap skips the typing`() {
        show()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag("intro").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Yes").assertIsDisplayed()
    }

    @Test
    fun `Yes accepts and offers Begin Awakening`() {
        show()
        compose.mainClock.advanceTimeBy(10_000)
        compose.onNodeWithText("Yes").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertThat(accepted).isTrue()
        compose.onNodeWithText("Accepted.").assertIsDisplayed()
        compose.onNodeWithText("Begin Awakening").assertIsDisplayed().performClick()
        assertThat(begun).isTrue()
        assertThat(closed).isFalse()
    }

    @Test
    fun `No says goodbye and closes the app`() {
        show()
        compose.mainClock.advanceTimeBy(10_000)
        compose.onNodeWithText("No").performClick()
        compose.mainClock.advanceTimeBy(300)
        assertThat(closed).isFalse() // the System answers first
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithContentDescription("Understood. The offer stands.").assertIsDisplayed()
        assertThat(closed).isTrue()
        assertThat(accepted).isFalse()
    }
}
