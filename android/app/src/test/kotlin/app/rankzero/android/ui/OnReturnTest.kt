package app.rankzero.android.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.rankzero.core.designsystem.component.LocalOnScreen
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnReturnTest {
    @get:Rule
    val compose = createComposeRule()

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    private val owner = Owner()
    private val onScreen = mutableStateOf(true)
    private var returns = 0

    private fun show() = compose.setContent {
        CompositionLocalProvider(LocalLifecycleOwner provides owner, LocalOnScreen provides onScreen.value) {
            OnReturn { returns++ }
        }
    }

    private fun goAwayAndBack() = compose.runOnIdle {
        owner.registry.currentState = Lifecycle.State.CREATED
        owner.registry.currentState = Lifecycle.State.RESUMED
    }

    @Test
    fun `quiet on first show, then once each time the screen comes back`() {
        show()
        compose.runOnIdle { assertThat(returns).isEqualTo(0) }
        goAwayAndBack()
        compose.runOnIdle { assertThat(returns).isEqualTo(1) }
        goAwayAndBack()
        compose.runOnIdle { assertThat(returns).isEqualTo(2) }
    }

    @Test
    fun `only paused (something over it, still visible) is not away`() {
        show()
        compose.runOnIdle {
            owner.registry.currentState = Lifecycle.State.STARTED
            owner.registry.currentState = Lifecycle.State.RESUMED
        }
        compose.runOnIdle { assertThat(returns).isEqualTo(0) }
    }

    @Test
    fun `a tab page kept ready off screen stays quiet, and reacts when it slides back in`() {
        onScreen.value = false
        show()
        goAwayAndBack()
        compose.runOnIdle { assertThat(returns).isEqualTo(0) }
        onScreen.value = true
        compose.runOnIdle { assertThat(returns).isEqualTo(1) }
    }
}
