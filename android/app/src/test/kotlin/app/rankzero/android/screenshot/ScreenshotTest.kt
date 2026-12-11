package app.rankzero.android.screenshot

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import app.rankzero.android.feature.auth.SignInContent
import app.rankzero.android.feature.auth.SignInUi
import app.rankzero.android.feature.awakening.AwakeningContent
import app.rankzero.android.feature.awakening.AwkStep
import app.rankzero.android.feature.awakening.AwkUi
import app.rankzero.android.feature.checkin.CheckinContent
import app.rankzero.android.feature.exercise.ExerciseContent
import app.rankzero.android.feature.intro.IntroScreen
import app.rankzero.android.feature.onboarding.OnbStep
import app.rankzero.android.feature.onboarding.OnbUi
import app.rankzero.android.feature.onboarding.OnboardingContent
import app.rankzero.android.feature.settings.SettingsContent
import app.rankzero.android.feature.status.StatusContent
import app.rankzero.android.feature.titles.TitlesContent
import app.rankzero.android.feature.today.TodayContent
import app.rankzero.android.feature.today.TodayUi
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.theme.RankZeroTheme
import app.rankzero.core.domain.game.Track
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Draws every main screen with sample data and saves a PNG of each to
 * `app/build/outputs/screenshots/` (CI uploads them as the `ui-screenshots` artifact),
 * so a UI change can be looked at without a phone.
 *
 * Every shot also fails if any visible text still looks like a resource key
 * (`knee_pushup_name`, `DAILY_QUEST`): game text must always reach the screen as words.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-xhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Test fun intro() = shot("01-intro") { IntroScreen(onBegin = {}) }

    @Test fun todayFirstDay() = shot("02-today-first-day") { today(Samples.me(questsCompleted = 0), Samples.quest()) }

    @Test fun todayInProgress() = shot("03-today-in-progress") { today(Samples.me(), Samples.quest(doneSets = 5)) }

    @Test fun todayComplete() = shot("04-today-complete") { today(Samples.me(), Samples.quest(doneSets = 99)) }

    @Test fun todayRestDay() = shot("05-today-rest-day") { today(Samples.me(), Samples.restDay()) }

    @Test fun todayNoSignal() = shot("06-today-no-signal") { today(Samples.me(), quest = null, offline = true) }

    @Test fun status() = shot("07-status") {
        StatusContent(Samples.me(), failed = false, gameData = gameData, onRetry = {})
    }

    @Test fun titles() = shot("08-titles") {
        TitlesContent(Samples.titles(unlocked = 3), equipped = "first_step", failed = false, onRetry = {}, onEquip = {})
    }

    @Test fun titlesNoneYet() = shot("09-titles-none-yet") {
        TitlesContent(Samples.titles(unlocked = 0), equipped = null, failed = false, onRetry = {}, onEquip = {})
    }

    @Test fun exerciseStart() = shot("10-exercise-start") { exercise(Samples.exercise(doneSets = 0)) }

    @Test fun exerciseRate() = shot("11-exercise-rate") { exercise(Samples.exercise(doneSets = 3)) }

    @Test fun exerciseFinished() = shot("12-exercise-finished") { exercise(Samples.exercise(doneSets = 3, finalized = true), xp = 45) }

    @Test fun checkin() = shot("13-checkin") { CheckinContent(saving = false) { _, _, _, _, _ -> } }

    @Test fun checkinPain() = shot("14-checkin-pain") { CheckinContent(saving = false, initialPain = true) { _, _, _, _, _ -> } }

    @Test fun settings() = shot("15-settings") {
        SettingsContent(Samples.meWithSettings(), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = {})
    }

    @Test fun settingsAiOn() = shot("16-settings-ai-on") {
        SettingsContent(Samples.meWithSettings(aiTuning = true), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = {})
    }

    @Test fun signIn() = shot("17-sign-in") { SignInContent(SignInUi(), showDev = false, onGoogle = {}, onDevSend = {}, onDevToken = {}, onDevVerify = {}) }

    @Test fun onboardingProfile() = shot("18-onboarding-profile") { onboarding(OnbUi(username = "Kestrel", birthYear = "1996")) }

    @Test fun onboardingGoals() = shot("19-onboarding-goals") { onboarding(OnbUi(step = OnbStep.GOALS, goals = setOf("habit", "strength"))) }

    @Test fun onboardingLimits() = shot("20-onboarding-limits") { onboarding(OnbUi(step = OnbStep.LIMITS, limitations = setOf("knees"), consent = true)) }

    @Test fun onboardingSchedule() = shot("21-onboarding-schedule") { onboarding(OnbUi(step = OnbStep.SCHEDULE)) }

    @Test fun onboardingSafety() = shot("22-onboarding-safety") { onboarding(OnbUi(step = OnbStep.SAFETY)) }

    @Test fun awakeningPush() = shot("23-awakening-push") { awakening(AwkUi(step = AwkStep.PUSH, partial = true)) }

    @Test fun awakeningCardio() = shot("24-awakening-cardio") { awakening(AwkUi(step = AwkStep.CARDIO, cardioMinutes = 12)) }

    @Test fun awakeningResult() = shot("25-awakening-result") { awakening(AwkUi(step = AwkStep.RESULT, result = Samples.awakeningResult())) }

    @Test fun guardCatchesRawKeys() {
        val failure = assertThrows(AssertionError::class.java) { shot("raw-key", save = false) { Text("knee_pushup_name") } }
        assertThat(failure).hasMessageThat().contains("knee_pushup_name")
    }

    @Composable
    private fun today(me: MeDto, quest: QuestDto?, offline: Boolean = false) = TodayContent(
        TodayUi(date = Samples.DATE, quest = quest, me = me, offline = offline, loading = false),
        takeXpGain = { 0 },
        onRetry = {},
        onOpenExercise = { _, _ -> },
        onCheckin = {},
    )

    @Composable
    private fun exercise(e: QuestExerciseDto, xp: Int? = null) =
        ExerciseContent(e, Samples.nextExercise(), xp, onClose = {}, onNext = {}, onSetDone = { _, _ -> }, onRate = {})

    private val gameData by lazy { GameData(RuntimeEnvironment.getApplication()) }

    @Composable
    private fun onboarding(ui: OnbUi) = OnboardingContent(
        ui,
        gameData.avatars,
        restDaysFor = { gameData.engine.restDays(it.sorted()) },
        onEdit = {},
        onBack = {},
        onNext = {},
    )

    @Composable
    private fun awakening(ui: AwkUi) = AwakeningContent(
        ui,
        unitOf = { track, stage -> gameData.config.stage(Track.valueOf(track.uppercase()), stage).unit.name.lowercase() },
        onEdit = {},
        onBack = {},
        onNext = {},
        onFinish = {},
    )

    private fun shot(name: String, save: Boolean = true, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { RankZeroTheme { Box(Modifier.fillMaxSize().systemBackdrop()) { content() } } }
        // Let windows materialise, System lines finish typing and bars charge up.
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()

        if (save) {
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File("build/outputs/screenshots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        val texts = visibleText(compose.onRoot(useUnmergedTree = true).fetchSemanticsNode())
        assertWithMessage("$name shows nothing").that(texts).isNotEmpty()
        assertWithMessage("$name shows raw resource keys instead of words")
            .that(texts.filter { RAW_KEY.containsMatchIn(it) })
            .isEmpty()
    }

    private fun visibleText(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            node.children.flatMap { visibleText(it) }

    private companion object {
        /** A word joined by underscores (`daily_checkin`, `DAILY_QUEST`): text a person should never see. */
        val RAW_KEY = Regex("""[A-Za-z0-9]_[A-Za-z0-9]""")
    }
}
