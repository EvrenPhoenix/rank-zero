package app.rankzero.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Records what a Challenger's first launch runs (the baseline profile): cold launch, intro,
 * Welcome, Create account, Sign in with passkey, and Recover account. No password or dev
 * backdoor exists in the passwordless architecture; authenticated tabs require a device
 * passkey credential provider.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(packageName = PACKAGE) {
        pressHome()
        startActivityAndWait()
        find(By.text("Yes")).click()
        find(By.text("Begin Awakening")).click()
        find(By.text("Create account")).click()
        find(By.text("Create your account"))
        device.pressBack()
        find(By.text("Sign in")).click()
        find(By.text("Sign in with passkey"))
        find(By.text("Recover account")).click()
        find(By.text("Recover your account"))
    }

    private fun MacrobenchmarkScope.find(selector: BySelector, timeoutMs: Long = 30_000): UiObject2 =
        device.wait(Until.findObject(selector), timeoutMs) ?: error("never showed: $selector")

    /** Scrolls the screen up until [selector] shows. */
    private fun MacrobenchmarkScope.reveal(selector: BySelector): UiObject2 {
        repeat(6) {
            device.wait(Until.findObject(selector), 2_000)?.let { return it }
            device.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.8f)
                ?: device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 20)
        }
        return find(selector, 2_000)
    }

    private companion object {
        const val PACKAGE = "app.rankzero.android.debug"
    }
}
