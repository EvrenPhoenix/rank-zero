package app.rankzero.android.feature.intro

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.rankzero.core.designsystem.theme.RankZeroTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DayStartPromptTest {
    @get:Rule
    val compose = createComposeRule()

    private var yes = false
    private var closed = false

    private fun show() {
        compose.mainClock.autoAdvance = false
        compose.setContent { RankZeroTheme { DayStartPrompt(date = "Sun, Dec 13", onYes = { yes = true }, onClose = { closed = true }) } }
    }

    @Test
    fun `answerable within a second`() {
        show()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("Ready for the new day?").assertIsDisplayed()
        compose.onNodeWithText("SUN, DEC 13").assertIsDisplayed()
        compose.onNodeWithText("Yes").assertIsDisplayed()
        compose.onNodeWithText("No").assertIsDisplayed()
    }

    @Test
    fun `Yes goes on to Home`() {
        show()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("Yes").performClick()
        assertThat(yes).isTrue()
        assertThat(closed).isFalse()
    }

    @Test
    fun `No says goodbye and closes the app`() {
        show()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("No").performClick()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithContentDescription("Understood. Come back when you're ready.").assertIsDisplayed()
        assertThat(closed).isTrue()
        assertThat(yes).isFalse()
    }
}
