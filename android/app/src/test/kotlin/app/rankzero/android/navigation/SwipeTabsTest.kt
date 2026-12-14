package app.rankzero.android.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import app.rankzero.core.designsystem.theme.RankZeroTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The five sections page by swipe, by tapping the dock or sliding along it, and Back returns to Today first. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h860dp-xhdpi")
class SwipeTabsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        compose.setContent { RankZeroTheme { SwipeTabs { page -> Text("page $page") } } }
    }

    // By the name a screen reader hears (the drawn label of a resting tab is see-through).
    private fun tab(label: String) = compose.onNode(hasContentDescription(label) and isSelectable())

    @Test
    fun `opens on Today`() {
        compose.onNodeWithText("page 0").assertIsDisplayed()
        tab("Today").assertIsSelected()
        tab("Status").assertIsNotSelected()
    }

    @Test
    fun `swiping moves one section along, both ways`() {
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.waitForIdle()
        compose.onNodeWithText("page 1").assertIsDisplayed()
        tab("Status").assertIsSelected()
        tab("Today").assertIsNotSelected()

        compose.onRoot().performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithText("page 0").assertIsDisplayed()
        tab("Today").assertIsSelected()
    }

    @Test
    fun `sliding a finger along the dock takes the pages with it`() {
        val dock = compose.onNodeWithTag("tab_dock")
        // All the way along: lands on the last section.
        dock.performTouchInput { swipe(Offset(left + 20f, centerY), Offset(right - 20f, centerY), durationMillis = 600) }
        compose.waitForIdle()
        compose.onNodeWithText("page 4").assertIsDisplayed()
        tab("Settings").assertIsSelected()

        // Back to the middle: lifting settles on the section under the finger.
        dock.performTouchInput { swipe(Offset(right - 20f, centerY), Offset(centerX, centerY), durationMillis = 600) }
        compose.waitForIdle()
        compose.onNodeWithText("page 2").assertIsDisplayed()
        tab("Party").assertIsSelected()
    }

    @Test
    fun `tapping a tab goes straight to it, Back returns to Today`() {
        tab("Titles").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("page 3").assertIsDisplayed()
        tab("Titles").assertIsSelected()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("page 0").assertIsDisplayed()
        tab("Today").assertIsSelected()
    }
}
