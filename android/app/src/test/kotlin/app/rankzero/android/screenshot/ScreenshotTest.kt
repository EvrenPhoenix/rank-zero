package app.rankzero.android.screenshot

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.rankzero.android.feature.auth.AuthScreenMode
import app.rankzero.android.feature.auth.AuthUiState
import app.rankzero.android.feature.auth.CreateAccountContent
import app.rankzero.android.feature.auth.RecoverAccountContent
import app.rankzero.android.feature.auth.RecoveryKeyScreen
import app.rankzero.android.feature.auth.SignInPasskeyContent
import app.rankzero.android.feature.auth.UsernameStatus
import app.rankzero.android.feature.auth.WelcomeContent
import app.rankzero.android.feature.awakening.AwakeningContent
import app.rankzero.android.feature.awakening.AwkStep
import app.rankzero.android.feature.awakening.AwkUi
import app.rankzero.android.feature.celebration.CelebrationOverlay
import app.rankzero.android.feature.checkin.CheckinContent
import app.rankzero.android.feature.exercise.ExerciseContent
import app.rankzero.android.feature.intro.DayStartPrompt
import app.rankzero.android.feature.intro.IntroPhase
import app.rankzero.android.feature.intro.IntroScreen
import app.rankzero.android.feature.onboarding.OnbStep
import app.rankzero.android.feature.onboarding.OnbUi
import app.rankzero.android.feature.onboarding.OnboardingContent
import app.rankzero.android.feature.party.ChatUi
import app.rankzero.android.feature.party.PartyChatContent
import app.rankzero.android.feature.party.PartyContent
import app.rankzero.android.feature.party.PartyUi
import app.rankzero.android.feature.settings.SettingsContent
import app.rankzero.android.feature.settings.SignOutStep
import app.rankzero.android.feature.share.ShareCard
import app.rankzero.android.feature.share.ShareCardData
import app.rankzero.android.feature.status.StatusContent
import app.rankzero.android.feature.titles.TitlesContent
import app.rankzero.android.feature.today.TodayContent
import app.rankzero.android.feature.today.TodayUi
import app.rankzero.android.navigation.TabDock
import app.rankzero.android.navigation.TabsFrame
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.QuestCheckinDto
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.repository.Celebration
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.designsystem.component.AvatarSpec
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.theme.RankZeroTheme
import app.rankzero.core.domain.game.Track
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.time.ZoneOffset
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws every main screen with sample data and saves a PNG of each to
 * `app/build/outputs/screenshots/` (CI uploads them as the `ui-screenshots` artifact),
 * so a UI change can be looked at without a phone.
 *
 * Every shot also fails if any visible text still looks like a resource key
 * (`knee_pushup_name`, `DAILY_QUEST`): game text must always reach the screen as words.
 *
 * Each shot is then compared, at half size, with the stored one in `app/src/test/screenshots/`,
 * so a change that alters a screen by accident fails CI. For an intended change, re-record:
 * `./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Pscreenshots.record=true`,
 * look at the changed PNGs and commit them. On a mismatch the test also writes
 * `build/outputs/screenshots/diff/<name>.png` (changed pixels in red) and `new/<name>.png`
 * (the shot to commit if the change is intended). Rendering is the same on every machine
 * (Robolectric draws with its own fonts), and nothing on screen reads the clock.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-xhdpi")
open class ScreenshotTest {
    /** Set in the review sets ([FullPageShots], [LargeTextShots]): save to this folder, never compare or store. */
    protected open val reviewDir: String? = null

    @get:Rule
    val compose = createComposeRule()

    @Test fun intro() = shot("01-intro") { IntroScreen(onAccept = {}, onBegin = {}, onClose = {}) }

    @Test fun introAccepted() = shot("41-intro-accepted") { IntroScreen(onAccept = {}, onBegin = {}, onClose = {}, initialPhase = IntroPhase.ACCEPTED) }

    @Test fun introDeclined() = shot("42-intro-declined") { IntroScreen(onAccept = {}, onBegin = {}, onClose = {}, initialPhase = IntroPhase.DECLINED) }

    @Test fun dayStart() = shot("43-day-start") { DayStartPrompt(date = "Sun, Dec 13", onYes = {}, onClose = {}) }

    @Test fun dayStartDeclined() = shot("44-day-start-declined") { DayStartPrompt(date = "Sun, Dec 13", onYes = {}, onClose = {}, declined = true) }

    @Test fun todayFirstDay() = shot("02-today-first-day") { today(Samples.me(questsCompleted = 0), Samples.quest()) }

    @Test fun todayInProgress() = shot("03-today-in-progress") { today(Samples.me(), Samples.quest(doneSets = 5)) }

    @Test fun todayComplete() = shot("04-today-complete") { today(Samples.me(), Samples.quest(doneSets = 99).copy(checkedIn = true)) }

    @Test fun todayRestDay() = shot("05-today-rest-day") { today(Samples.me(), Samples.restDay()) }

    @Test fun todayNoSignal() = shot("06-today-no-signal") { today(Samples.me(), quest = null, offline = true) }

    @Test fun status() = shot("07-status") {
        StatusContent(Samples.me(), failed = false, gameData = gameData, onRetry = {})
    }

    /**
     * Rank C for a Challenger with bad knees who is past full push-ups: the milestones show the
     * diamond push-ups they do now and the brisk walk their ladder stops at, not the easy jog.
     */
    @Test fun statusMilestones() = shot("52-status-milestones") {
        StatusContent(Samples.meAtRankD(), failed = false, gameData = gameData, onRetry = {})
    }

    /** The tab dock under Status, as the app shows it: Status is open in the bubble. */
    @Test fun tabDock() = shot("38-tab-dock") {
        TabsFrame(dock = { TabDock(selected = { 1 }, position = { 1f }, onSelect = {}) }) {
            StatusContent(Samples.me(), failed = false, gameData = gameData, onRetry = {})
        }
    }

    /** Mid-swipe from Status to Party: the bubble stretched between the two, names cross-fading. */
    @Test fun tabDockSwipe() = shot("39-tab-dock-swipe") {
        TabsFrame(dock = { TabDock(selected = { 1 }, position = { 1.5f }, onSelect = {}) }) {
            StatusContent(Samples.me(), failed = false, gameData = gameData, onRetry = {})
        }
    }

    @Test fun titles() = shot("08-titles") {
        TitlesContent(Samples.titles(unlocked = 10), equipped = "wall_breaker", failed = false, onRetry = {}, onEquip = {}, username = "Kestrel", rank = "C")
    }

    @Test fun titlesNoneYet() = shot("09-titles-none-yet") {
        TitlesContent(Samples.titles(unlocked = 0), equipped = null, failed = false, onRetry = {}, onEquip = {}, username = "Kestrel", rank = "F")
    }

    @Test fun titleDetailUnlocked() = shot("60-title-detail-unlocked") {
        val t = Samples.titles(unlocked = 10).first { it.id == "unbroken" }
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
        ) {
            app.rankzero.android.feature.titles.TitleDetailContent(
                title = t,
                isEquipped = false,
                username = "Kestrel",
                rank = "B",
                onEquip = {},
                onDismiss = {},
            )
        }
    }

    @Test fun titleDetailLocked() = shot("61-title-detail-locked") {
        val t = Samples.titles(unlocked = 6).first { it.id == "iron_will" }
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
        ) {
            app.rankzero.android.feature.titles.TitleDetailContent(
                title = t,
                isEquipped = false,
                username = "Kestrel",
                rank = "D",
                onEquip = {},
                onDismiss = {},
            )
        }
    }

    @Test fun titleGuide() = shot("62-title-guide") {
        app.rankzero.android.feature.titles.TitleGuideContent(
            titles = Samples.titles(unlocked = 6),
            equippedId = "first_step",
            onSelectTitle = {},
            onDismiss = {},
        )
    }

    @Test fun exerciseStart() = shot("10-exercise-start") { exercise(Samples.exercise(doneSets = 0)) }

    @Test fun exerciseRate() = shot("11-exercise-rate") { exercise(Samples.exercise(doneSets = 3)) }

    /** Resting after set 1: the ring counts down (10 s of the shot's clock pass), Next names set 2. */
    @Test fun exerciseRest() = shot("37-exercise-rest") { exercise(Samples.exercise(doneSets = 1), restAtStart = 45) }

    @Test fun exerciseFinished() = shot("12-exercise-finished") { exercise(Samples.exercise(doneSets = 3, finalized = true), xp = 45) }

    @Test fun checkin() = shot("13-checkin") { CheckinContent(saving = false, onBack = {}) { _, _, _, _, _ -> } }

    @Test fun checkinPain() = shot("14-checkin-pain") { CheckinContent(saving = false, initial = QuestCheckinDto(energy = 2, soreness = 3, sleep = 2, pain = true, painArea = "Left knee")) { _, _, _, _, _ -> } }

    @Test fun settings() = shot("15-settings") {
        SettingsContent(Samples.meWithSettings(), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> })
    }

    @Test fun settingsAiOn() = shot("16-settings-ai-on") {
        SettingsContent(Samples.meWithSettings(aiTuning = true, aiPersonal = true), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> })
    }

    @Test fun settingsNotificationsOff() = shot("35-settings-notifications-off") {
        SettingsContent(Samples.meWithSettings(), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> }, notificationsBlocked = true)
    }

    @Test fun settingsInfo() = shot("40-settings-info") {
        SettingsContent(Samples.meWithSettings(aiTuning = true), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> }, openInfo = "System tuning")
    }

    @Test fun settingsSignOutUnsaved() = shot("45-settings-signout-unsaved") {
        SettingsContent(Samples.meWithSettings(), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> }, signOutStep = SignOutStep.UNSAVED)
    }

    // Dialogs (SystemDialog), opened the way a person opens them.
    @Test fun settingsDelete() = shot("47-settings-delete", open = { tap(hasText("Delete my account")) }) {
        SettingsContent(Samples.meWithSettings(), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> })
    }

    @Test fun settingsAiConsent() = shot("48-settings-ai-consent", open = { tap(hasContentDescription("System tuning")) }) {
        SettingsContent(Samples.meWithSettings(), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> })
    }

    @Test fun partyLeave() = shot("49-party-leave", open = { tap(hasText("Leave party")) }) {
        party(PartyUi(loading = false, party = Samples.party(), myUserId = Samples.MY_ID))
    }

    @Test fun exerciseAdjust() = shot("50-exercise-adjust", open = { tap(hasText("Adjust", substring = true)) }) {
        exercise(Samples.exercise(doneSets = 3))
    }

    /** Adjusting a timed set: shown as a clock, moved a minute at a time. */
    @Test fun exerciseAdjustTimed() = shot("55-exercise-adjust-timed", open = { tap(hasText("Adjust", substring = true)) }) {
        exercise(Samples.timedExercise())
    }

    @Test fun partyChatReport() = shot(
        "51-party-chat-report",
        open = {
            // Hold a message from someone else (a finger: with the shot's clock paused, a screen reader's hold
            // is never recomposed), then pick Report from its menu.
            compose.onAllNodes(hasText("The Rift is under half", substring = true))[0].performTouchInput { longClick() }
            settle()
            tap(hasText("Report"))
        },
    ) { chat(Samples.chat(mode = "text")) }

    @Test fun partyChatMenu() = shot(
        "53-party-chat-menu",
        // Hold a message from someone else: its menu opens below it.
        open = { compose.onAllNodes(hasText("The Rift is under half", substring = true))[0].performTouchInput { longClick() } },
    ) { chat(Samples.chat(mode = "text")) }

    @Test fun partyMemberMenu() = shot("54-party-member-menu", open = { tap(hasContentDescription("Options for Wren")) }) {
        party(PartyUi(loading = false, party = Samples.party(), myUserId = Samples.MY_ID))
    }

    @Test fun settingsSignOutSaving() = shot("46-settings-signout-saving") {
        SettingsContent(Samples.meWithSettings(), message = null, onSetReminder = {}, onSetAiTuning = {}, onExport = {}, onSignOut = {}, onDelete = { _ -> }, signOutStep = SignOutStep.SAVING)
    }

    @Test fun signIn() = shot("17-sign-in") {
        WelcomeContent(onCreateAccount = {}, onSignIn = {}, onRecoverAccount = {}, onOpenLegal = {})
    }

    @Test fun signInRegister() = shot("56-sign-in-register") {
        CreateAccountContent(
            ui = AuthUiState(
                mode = AuthScreenMode.CREATE_ACCOUNT,
                username = "Kestrel99",
                usernameStatus = UsernameStatus.Available("Kestrel99", "Username available"),
            ),
            onBack = {},
            onUsernameChange = {},
            onRetryAvailability = {},
            onCreateAccount = {},
            onGoSignIn = {},
            onOpenLegal = {},
        )
    }

    @Test fun signInRecover() = shot("57-sign-in-recover") {
        RecoverAccountContent(
            ui = AuthUiState(
                mode = AuthScreenMode.RECOVER,
                username = "Kestrel99",
                recoveryKeyInput = "K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA",
            ),
            onBack = {},
            onUsernameChange = {},
            onRecoveryKeyChange = {},
            onImportedContent = {},
            onImportError = {},
            onSubmitRecover = {},
        )
    }

    @Test fun signInPasskey() = shot("58-sign-in-passkey") {
        SignInPasskeyContent(
            ui = AuthUiState(mode = AuthScreenMode.SIGN_IN),
            onBack = {},
            onSignInWithPasskey = {},
            onGoRecover = {},
            onGoCreateAccount = {},
            onOpenLegal = {},
        )
    }

    @Test fun recoveryKey() = shot("59-recovery-key") {
        RecoveryKeyScreen(
            formattedKey = "K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA",
            username = "Kestrel99",
            isOnboarding = true,
            onContinue = {},
            verificationGroups = 2 to 6,
        )
    }

    @Test fun onboardingProfile() = shot("18-onboarding-profile") { onboarding(OnbUi(username = "Kestrel", birthYear = "1996")) }

    @Test fun onboardingGoals() = shot("19-onboarding-goals") { onboarding(OnbUi(step = OnbStep.GOALS, goals = setOf("habit", "strength"))) }

    @Test fun onboardingLimits() = shot("20-onboarding-limits") { onboarding(OnbUi(step = OnbStep.LIMITS, limitations = setOf("knees"), consent = true)) }

    @Test fun onboardingSchedule() = shot("21-onboarding-schedule") { onboarding(OnbUi(step = OnbStep.SCHEDULE)) }

    @Test fun onboardingSafety() = shot("22-onboarding-safety") { onboarding(OnbUi(step = OnbStep.SAFETY)) }

    @Test fun awakeningPush() = shot("23-awakening-push") { awakening(AwkUi(step = AwkStep.PUSH, partial = true)) }

    @Test fun awakeningCardio() = shot("24-awakening-cardio") { awakening(AwkUi(step = AwkStep.CARDIO, cardioMinutes = 12)) }

    @Test fun awakeningResult() = shot("25-awakening-result") { awakening(AwkUi(step = AwkStep.RESULT, result = Samples.awakeningResult())) }

    @Test fun partyNone() = shot("26-party-none") { party(PartyUi(loading = false)) }

    @Test fun partyFinding() = shot("32-party-finding") { party(PartyUi(loading = false, matchingSince = "2026-12-11T09:00:00Z")) }

    @Test fun celebrateTitle() = shot("33-celebrate-title") {
        today(Samples.me(), Samples.quest(doneSets = 99))
        CelebrationOverlay(Celebration(1, "title_unlocked", buildJsonObject { put("titleId", "spark_3") }), onDismiss = {})
    }

    @Test fun celebrateLevel() = shot("34-celebrate-level") {
        today(Samples.me(), Samples.quest(doneSets = 99))
        CelebrationOverlay(Celebration(2, "level_up", buildJsonObject { put("to", 5) }), onDismiss = {})
    }

    /** Everyone's first rank-up: F to E at Level 2. */
    @Test fun celebrateRank() = shot("36-celebrate-rank") {
        today(Samples.me(), Samples.quest(doneSets = 99))
        val stats = { s: Int, e: Int, a: Int, v: Int, l: Int ->
            buildJsonObject { put("strength", s); put("endurance", e); put("agility", a); put("vitality", v); put("level", l) }
        }
        CelebrationOverlay(
            Celebration(3, "rank_up", buildJsonObject { put("from", "F"); put("to", "E"); put("statsBefore", stats(6, 5, 4, 6, 1)); put("statsAfter", stats(7, 6, 5, 7, 2)) }),
            onDismiss = {},
        )
    }

    @Test fun party() = shot("27-party") { party(PartyUi(loading = false, party = Samples.party(), myUserId = Samples.MY_ID)) }

    @Test fun partyRiftCleared() = shot("28-party-rift-cleared") {
        party(PartyUi(loading = false, party = Samples.party(cleared = true), myUserId = "u-wren"))
    }

    @Test fun partyChat() = shot("29-party-chat") { chat(Samples.chat(mode = "text")) }

    @Test fun partyChatSignals() = shot("30-party-chat-signals") { chat(Samples.chat(mode = "signals")) }

    @Test fun shareCard() = shot("31-share-card") {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), contentAlignment = Alignment.Center) {
            val a = gameData.avatars.first { it.id == "a03" }
            ShareCard(ShareCardData("Wren", AvatarSpec(a.id, a.shape, a.palette, a.glyph), "D", 9, 12, "week_warden", xpProgress = 0.6f, riftSealed = true))
        }
    }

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
        hour = 9,
    )

    @Composable
    private fun exercise(e: QuestExerciseDto, xp: Int? = null, restAtStart: Int = 0) =
        ExerciseContent(
            e,
            Samples.nextExercise(),
            xp,
            onClose = {},
            onNext = {},
            onSetDone = { _, _ -> },
            onRate = {},
            step = 1 to 4,
            restAtStart = restAtStart,
            clockMs = { compose.mainClock.currentTime },
        )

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
    private fun party(ui: PartyUi) = PartyContent(
        ui,
        avatarOf = { id ->
            val a = gameData.avatars.firstOrNull { it.id == id } ?: gameData.avatars.first()
            AvatarSpec(a.id, a.shape, a.palette, a.glyph)
        },
        onRetry = {},
        onCreate = {},
        onJoin = {},
        onFindMatch = {},
        onStopMatch = {},
        onShare = {},
        onRenew = {},
        onRemove = {},
        onLeave = {},
        onOpenChat = {},
    )

    @Composable
    private fun chat(ui: ChatUi) = PartyChatContent(
        ui,
        avatarOf = { id ->
            val a = gameData.avatars.firstOrNull { it.id == id } ?: gameData.avatars.first()
            AvatarSpec(a.id, a.shape, a.palette, a.glyph)
        },
        onBack = {},
        onDraft = {},
        onSend = {},
        onSignal = {},
        onRetry = {},
        onOlder = {},
        onReport = { _, _ -> },
        onBlock = {},
        onReload = {},
        zone = ZoneOffset.UTC,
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

    /** Draws [content]; [open] then does what a person does to open a dialog or menu over it (tap, hold). */
    private fun shot(name: String, save: Boolean = true, open: (() -> Unit)? = null, content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent { RankZeroTheme { Box(Modifier.fillMaxSize().systemBackdrop()) { content() } } }
        // Let windows materialise, System lines finish typing and bars charge up.
        settle()
        // A dialog's or menu's window composes a frame after the tap, so give it a second settle to ease into place.
        open?.let { it(); settle(); settle() }

        val image = if (save) capture() else null
        image?.let { save(it, File(reviewDir?.let { dir -> File(OUT, dir) } ?: OUT, "$name.png")) }

        val texts = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().flatMap(::visibleText)
        assertWithMessage("$name shows nothing").that(texts).isNotEmpty()
        assertWithMessage("$name shows raw resource keys instead of words")
            .that(texts.filter { RAW_KEY.containsMatchIn(it) })
            .isEmpty()

        if (reviewDir == null) image?.let { compareWithStored(name, it) }
        checkScreenReader(name)
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(10_000)
        compose.waitForIdle()
    }

    /** Taps the first control [matcher] finds (below the fold too, as a scroll would reach it). */
    private fun tap(matcher: SemanticsMatcher) {
        compose.onAllNodes(matcher)[0].performSemanticsAction(SemanticsActions.OnClick)
        // With the clock paused nothing else tells composition that the tap changed state.
        Snapshot.sendApplyNotifications()
    }

    /**
     * The screen as a phone shows it. A menu has its own window, placed beside what opened it, so it is
     * drawn where that window sits; a dialog (its own window too) is drawn over the middle behind a scrim.
     */
    private fun capture(): Bitmap {
        val window = isDialog() or hasAnyDescendant(isDialog()) or isPopup() or hasAnyDescendant(isPopup())
        val screenRoot = compose.onAllNodes(isRoot()).filterToOne(!window)
        val screen = screenRoot.captureToImage().asAndroidBitmap()
        val menus = compose.onAllNodes(isPopup())
        val dialogs = compose.onAllNodes(isDialog())
        val menuCount = menus.fetchSemanticsNodes().size
        if (menuCount == 0 && dialogs.fetchSemanticsNodes().isEmpty()) return screen
        val origin = screenRoot.fetchSemanticsNode().positionOnScreen
        return screen.copy(Bitmap.Config.ARGB_8888, true).also { out ->
            Canvas(out).apply {
                for (i in 0 until menuCount) {
                    val at = menus[i].fetchSemanticsNode().positionOnScreen - origin
                    drawBitmap(menus[i].captureToImage().asAndroidBitmap(), at.x, at.y, null)
                }
                if (dialogs.fetchSemanticsNodes().isNotEmpty()) {
                    val box = dialogs.onFirst().captureToImage().asAndroidBitmap()
                    drawColor(SCRIM)
                    drawBitmap(box, (out.width - box.width) / 2f, (out.height - box.height) / 2f, null)
                }
            }
        }
    }

    /**
     * What a screen reader hears, one stop per line, saved beside the shots in `talkback/` for review;
     * and two rules: everything that can be tapped or typed into says what it is, and progress bars and
     * rings stay silent (the text beside each one says its value, so a bare "55 percent" would repeat it).
     */
    private fun checkScreenReader(name: String) {
        val stops = mutableListOf<String>()
        val unlabelled = mutableListOf<String>()
        val bars = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            val c = node.config
            // TalkBack reads a description in place of the text, then the state, the role and what a tap does.
            val label = (c.getOrNull(SemanticsProperties.ContentDescription)?.takeIf { it.isNotEmpty() }
                ?: (c.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + listOfNotNull(c.getOrNull(SemanticsProperties.EditableText)?.text)))
                .filter { it.isNotBlank() }
                .joinToString(", ")
            val state = c.getOrNull(SemanticsProperties.StateDescription)
                ?: c.getOrNull(SemanticsProperties.ToggleableState)?.toString()
                ?: c.getOrNull(SemanticsProperties.Selected)?.let { if (it) "selected" else "not selected" }
            val tap = c.getOrNull(SemanticsActions.OnClick)
            val hold = c.getOrNull(SemanticsActions.OnLongClick)
            val parts = listOfNotNull(
                label.ifBlank { null },
                state,
                c.getOrNull(SemanticsProperties.Role)?.toString(),
                "heading".takeIf { SemanticsProperties.Heading in c },
                c.getOrNull(SemanticsProperties.PaneTitle)?.let { "window: $it" },
                "disabled".takeIf { SemanticsProperties.Disabled in c },
                tap?.let { "tap" + (it.label?.let { l -> ": $l" } ?: "") },
                hold?.let { "hold" + (it.label?.let { l -> ": $l" } ?: "") },
                "type".takeIf { SemanticsActions.SetText in c },
            )
            if (parts.isNotEmpty()) stops += parts.joinToString(" | ").replace("\n", " ")
            if ((tap != null || SemanticsActions.SetText in c) && label.isBlank()) unlabelled += parts.joinToString(" | ")
            c.getOrNull(SemanticsProperties.ProgressBarRangeInfo)?.let {
                if (it != ProgressBarRangeInfo.Indeterminate && SemanticsActions.SetProgress !in c) bars += "${it.current} of ${it.range.endInclusive}"
            }
            node.children.forEach(::walk)
        }
        // An open dialog or menu takes the screen reader's focus (and behind a dialog nothing is reachable), so only it is read.
        val roots = compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        roots.filter { it.holds(SemanticsProperties.IsDialog) }
            .ifEmpty { roots.filter { it.holds(SemanticsProperties.IsPopup) } }
            .ifEmpty { roots }
            .forEach(::walk)
        if (reviewDir == null) File(OUT, "talkback/$name.txt").apply { parentFile?.mkdirs() }.writeText(stops.joinToString("\n", postfix = "\n"))

        assertWithMessage("$name has controls a screen reader can't name (give each a label)").that(unlabelled).isEmpty()
        assertWithMessage("$name has progress bars a screen reader reads on their own (keep them silent)").that(bars).isEmpty()
    }

    /** Compares the shot at half size (one pixel per dp) with the stored one, or stores it when recording. */
    private fun compareWithStored(name: String, full: Bitmap) {
        val shot = Bitmap.createScaledBitmap(full, full.width / 2, full.height / 2, true)
        val stored = File(STORED, "$name.png")
        listOf("diff", "new").forEach { File(OUT, "$it/$name.png").delete() }
        if (RECORD) return save(shot, stored)

        assertWithMessage("$name has no stored screenshot yet. $HOW_TO_RECORD").that(stored.exists()).isTrue()
        val expected = BitmapFactory.decodeFile(stored.path)
        assertWithMessage("$name size changed. $HOW_TO_RECORD")
            .that("${shot.width}x${shot.height}").isEqualTo("${expected.width}x${expected.height}")

        val n = shot.width * shot.height
        val now = IntArray(n).also { shot.getPixels(it, 0, shot.width, 0, 0, shot.width, shot.height) }
        val was = IntArray(n).also { expected.getPixels(it, 0, shot.width, 0, 0, shot.width, shot.height) }
        val diff = IntArray(n)
        var changed = 0
        for (i in 0 until n) {
            if (maxChannelDelta(now[i], was[i]) > TOLERANCE) {
                changed++
                diff[i] = CHANGED
            } else {
                diff[i] = dim(was[i])
            }
        }
        if (changed > 0) {
            save(Bitmap.createBitmap(diff, shot.width, shot.height, Bitmap.Config.ARGB_8888), File(OUT, "diff/$name.png"))
            save(shot, File(OUT, "new/$name.png"))
        }
        assertWithMessage(
            "$name differs from src/test/screenshots/$name.png in $changed pixels " +
                "(changed pixels in red: build/outputs/screenshots/diff/$name.png). If the change is intended: $HOW_TO_RECORD",
        ).that(changed).isEqualTo(0)
    }

    private fun save(image: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun maxChannelDelta(a: Int, b: Int): Int =
        (0 until 32 step 8).maxOf { shift -> kotlin.math.abs((a ushr shift and 0xFF) - (b ushr shift and 0xFF)) }

    /** The stored pixel at a third of its brightness, so the red changes stand out. */
    private fun dim(c: Int): Int =
        (0xFF shl 24) or ((c ushr 16 and 0xFF) / 3 shl 16) or ((c ushr 8 and 0xFF) / 3 shl 8) or ((c and 0xFF) / 3)

    /** Whether this node or one inside it marks a [window] of its own (a dialog's or a menu's). */
    private fun SemanticsNode.holds(window: SemanticsPropertyKey<Unit>): Boolean = window in config || children.any { it.holds(window) }

    private fun visibleText(node: SemanticsNode): List<String> =
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
            node.children.flatMap { visibleText(it) }

    private companion object {
        /** Full-size shots for people to look at (the CI artifact). */
        val OUT = File("build/outputs/screenshots")

        /** Half-size shots the test compares against, kept in git. */
        val STORED = File("src/test/screenshots")

        /** `-Pscreenshots.record=true` rewrites the stored shots instead of comparing. */
        val RECORD = System.getProperty("rankzero.screenshots.record") == "true"

        const val HOW_TO_RECORD =
            "Re-record with ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Pscreenshots.record=true and commit the PNGs."

        /** Largest per-channel difference that still counts as the same pixel (rounding only). */
        const val TOLERANCE = 3

        const val CHANGED = 0xFFFF2D55.toInt()

        /** The dim a phone puts behind a dialog. */
        const val SCRIM = 0x99000000.toInt()

        /** A word joined by underscores (`daily_checkin`, `DAILY_QUEST`): text a person should never see. */
        val RAW_KEY = Regex("""[A-Za-z0-9]_[A-Za-z0-9]""")
    }
}

/**
 * Every shot again at 2400dp tall, so what sits below the fold can be checked too. For review
 * only (nothing is compared or stored): `./gradlew :app:testDebugUnitTest --tests '*FullPageShots*'
 * -Pscreenshots.full=true`, then look in `app/build/outputs/screenshots/full/`.
 */
@Config(qualifiers = "w400dp-h2400dp-xhdpi")
class FullPageShots : ScreenshotTest() {
    override val reviewDir = "full"
}

/**
 * Every shot with the phone's text size at its largest (200%), 2400dp tall, to check that no
 * text is cut off or overlaps and nothing needed scrolls out of reach. For review only:
 * `./gradlew :app:testDebugUnitTest --tests '*LargeTextShots*' -Pscreenshots.large=true`,
 * then look in `app/build/outputs/screenshots/large-text/`.
 */
@Config(qualifiers = "w400dp-h2400dp-xhdpi", fontScale = 2.0f)
class LargeTextShots : ScreenshotTest() {
    override val reviewDir = "large-text"
}
