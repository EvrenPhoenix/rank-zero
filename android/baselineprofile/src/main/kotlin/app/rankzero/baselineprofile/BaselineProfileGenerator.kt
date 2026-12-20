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
 * Records what a Challenger's first minutes run (the baseline profile): launch, the intro and the test sign-in (first
 * pass only), Today, an exercise, the check-in and every tab. Runs on the e2e build, which talks
 * to a local Worker at 127.0.0.1:8787 (`adb reverse`) and has the test sign-in; the email of a Challenger already
 * set up there comes in as the instrumentation argument `email` (the CI workflow makes one with
 * scripts/android-e2e.sh's first step). Finds controls by the texts and names the e2e script uses.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    private val username: String =
        InstrumentationRegistry.getArguments().getString("username")
            ?: error("pass the Challenger's username: -Pandroid.testInstrumentationRunnerArguments.username=…")

    private val password: String =
        InstrumentationRegistry.getArguments().getString("password")
            ?: error("pass the Challenger's password: -Pandroid.testInstrumentationRunnerArguments.password=…")

    /**
     * Launch to Today. Not a startup profile (`includeInStartupProfile`): R8's startup dex layout
     * cost 128 KB of APK (+5.5%) for an app whose code fits in one dex (PLAN item 1).
     */
    @Test
    fun startup() = rule.collect(packageName = PACKAGE) {
        openToday()
    }

    /** What follows in a first day: an exercise, the check-in and every tab. */
    @Test
    fun firstDay() = rule.collect(packageName = PACKAGE) {
        openToday()

        find(By.text("Start")).click()
        find(By.text("Tap when done"))
        device.pressBack()
        find(By.text("NEXT UP"))

        reveal(By.text("Daily check-in")).click()
        find(By.text("How is your body today?"))
        device.pressBack()
        find(By.text("NEXT UP"))

        for ((tab, shows) in listOf("Status" to "PROFILE", "Party" to "WITH FRIENDS", "Titles" to "Titles", "Settings" to "REMINDERS")) {
            find(By.desc(tab)).click()
            find(By.text(shows))
        }
        device.pressBack() // another tab's Back goes to Today
        find(By.text("NEXT UP"))
    }

    /** Opens the app on Today: signs in on the first pass, says Yes if a new day is asked about. */
    private fun MacrobenchmarkScope.openToday() {
        pressHome()
        startActivityAndWait()
        val until = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < until) {
            when {
                device.hasObject(By.text("NEXT UP")) -> return
                device.hasObject(By.text("Ready for the new day?")) -> device.findObject(By.text("Yes"))?.click()
                device.hasObject(By.text("Yes")) -> signIn() // the intro: only on the first pass
            }
            Thread.sleep(250)
        }
        error("Today never showed")
    }

    private fun MacrobenchmarkScope.signIn() {
        find(By.text("Yes")).click()
        find(By.text("Begin Awakening")).click()
        find(By.text("Sign in with your username and account password."))
        reveal(By.text("Username")).click()
        device.executeShellCommand("input text $username")
        reveal(By.text("Account password")).click()
        device.executeShellCommand("input text $password")
        if (device.executeShellCommand("dumpsys input_method").contains(Regex("mInputShown=true|isInputViewShown=true"))) {
            device.pressBack()
        }
        device.findObjects(By.text("Sign in")).maxByOrNull { it.visibleBounds.bottom }?.click()
            ?: error("Sign in submit button not found")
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
