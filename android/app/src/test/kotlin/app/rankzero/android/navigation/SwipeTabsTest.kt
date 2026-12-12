package app.rankzero.android.navigation

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import app.rankzero.core.designsystem.theme.RankZeroTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The five sections page by swipe, by tapping the dock, and Back returns to Today first. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h860dp-xhdpi")
class SwipeTabsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        compose.setContent { RankZeroTheme { SwipeTabs { page -> Text("page $page") } } }
    }

    private fun tab(label: String) = compose.onNode(hasText(label) and isSelectable())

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
