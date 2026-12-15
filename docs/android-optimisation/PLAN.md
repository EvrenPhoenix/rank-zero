# Android optimisation plan (living)

Read [`README.md`](README.md) for how to use and update this file.
**Last updated:** 2026-12-14, PR #130 (Claude Code).

## Baseline

Optimised `staging` build (R8 + resource shrinking), measured in a cloud session with
[`scripts/apk-breakdown.py`](../../scripts/apk-breakdown.py) unless noted.

| Metric | Before #99 | After #99 | Now (#126) | Notes |
|--------|-----------|-----------|------------|-------|
| APK file | 2,712 KB | **2,327 KB (−14%)** | **2,320 KB** | Unsigned staging APK. The UI work from #101 to #125 added 35 KB (2,362 KB); #126 took 42 KB off. |
| dex (stored / raw) | 1,982 / 3,905 KB | 1,981 / 3,905 KB | 2,008 / 3,950 KB | Now 4,733 classes, 25.1k method refs. Compose, OkHttp/Retrofit, Room, WorkManager, Hilt, Credentials. |
| resources.arsc | 461 KB (97 configurations) | **77 KB (12)** | 79 KB | Library strings in ~80 languages removed (see Decisions). |
| assets (stored / raw) | 49 / 156 KB | same | **8 / 27 KB** | Game config (13 KB raw) and the baseline profile. OkHttp's `PublicSuffixDatabase.list` (130 KB raw) left out since #126. |
| native libs | 64 KB | same | same | `androidx.graphics.path`, DataStore shared counter (arm64, x86, x86_64). |
| Baseline profile | libraries only (8,145 rules, 0 for app code) | **+ all app code** (6,672 app rules after wildcard expansion) | same | Hand-written, `app/src/main/baseline-prof.txt`. |
| Main thread in `Application.onCreate` | WorkManager start + network/database graph (via `ReminderScheduler`) | **notification channel only** | same | The rest runs on the `rz-startup` thread. |
| HTTP connection pools | 2 (plain + authed client) | **1** | same | The authed client is built from the plain one. |
| Compose | Strong skipping and pausable composition on | same | every restartable composable skippable | Now `app` 107 composables (94 restartable, all skippable), `core:designsystem` 34 (29, all skippable). Count from a full compile: an incremental build reports only the files it recompiled (`MEASURE.md`). |
| Cold start, memory (CI emulator) | not measured | not measured | **2,273 ms** cold start without compiled code, **2,045 ms** with the baseline profile (−10%); 32 MB total PSS on sign-in | API 35 x86_64 emulator, medians of 5, first run (#127, 2026-12-14); first launch after install 2,123 ms. The next run on the same build measured 988 / 883 ms: runners differ about twofold, so compare builds within one run (the profile saved 10–11% in both). With the recorded profile next to the hand-written one (#147): 1,705 → 1,068 ms (−37%), against 1,829 → 1,248 ms (−32%) on the run just before it. |
| Cold start, jank, memory (device) | not measured yet | not measured yet | phone: not measured yet | Needs a phone: [`MEASURE.md`](MEASURE.md). Since #127 every CI run puts emulator cold starts (no compiled code / baseline profile) and memory in its job summary; they only compare builds. |

## Opportunities

Highest value first. Status: **open**, **needs device** (cannot be measured or done in a
cloud session), **done** (moved to Done).

| # | Area | Opportunity | Impact | Effort | Status |
|---|------|-------------|--------|--------|--------|
| 1 | Startup | Generated Baseline Profile and startup profile (Macrobenchmark module + `androidx.baselineprofile` plugin) to replace the hand-written whole-app profile; the startup profile also lets R8 lay out the dex for startup. | High | Medium | done for the baseline profile (#147): `app/src/main/generated/baselineProfiles/baseline-prof.txt`, recorded on CI's emulator over launch → Today and a first day (an exercise, the check-in, every tab), next to the hand-written whole-app one (which keeps every screen it didn't walk compiled); same APK size (2,321 KB). **Startup profile left out:** R8's startup dex layout made the APK 128 KB bigger (2,449 KB, +5.5%; 31.5k method refs instead of 25.1k), as it holds back optimisations across the startup boundary, for an app whose code fits in one dex. Worth another look only with phone numbers showing slow class loading at launch. |
| 2 | Rendering, low-end | The tab dock bubble's two `dropShadow`s were re-rendered on every frame of a swipe or slide. Since #101 the moving tab indicator has no shadow (in the Obsidian look, #102, a raised pill with a 1dp accent edge). | Medium | Low | done #101 |
| 3 | Low-end, older Android | `dropShadow` on Android 8–11, where blur has no `RenderEffect`. Now only on the emphasised panel, primary buttons, rank badges, the sign-in mark and the dock (5 code sites, was 15; normal panels have none): still check frame times on an old phone. | Medium | Low | needs device |
| 4 | Startup | `RootViewModel` enqueued the reminder on the main thread during the first composition, repeating what `RankZeroApplication` already does from the same cache on `rz-startup`. | Low | Low | done #100 |
| 5 | Size | R8 `-repackageclasses`. **Measured 2026-12-14: nothing to do.** R8's full mode (AGP's default) already moves the classes it renames into one package: in the staging build 5,438 of the 5,605 renamed classes sit in the root package with or without the rule, and the APK (2,321 KB) and dex (2,011 KB stored) don't change by a byte. | — | — | closed |
| 6 | Size | OkHttp's `PublicSuffixDatabase.list` (~40 KB stored) is only used for cookies, which the app doesn't use; exclude it only with a test proving nothing loads it. | Low | Low | done #126 |
| 7 | Memory | Rank-up and share-card bitmaps: check they are released after sharing (`dumpsys meminfo` after several shares). | Low | Low | needs device |
| 8 | Battery | Confirm with `dumpsys jobscheduler` that sync jobs keep their network constraint and the outbox replay doesn't wake the phone more than needed. | Low | Low | needs device |
| 9 | Rendering | `ExerciseFigure` still allocates small closures per animation frame; only act if traces show GC during Exercise. | Low | Low | open |

## Done

| PR | Change | Result |
|----|--------|--------|
| #92 | Looping animations stop off screen and with animations off (`loopsAllowed()`); backdrop gradient cached. | No frames requested by hidden pages. |
| #99 | Whole-app baseline profile (`app/src/main/baseline-prof.txt`). | App code is compiled ahead of time at install, so the first launch and first swipes don't run interpreted. |
| #99 | Startup housekeeping (WorkManager, periodic sync, reminders) moved off the main thread with `dagger.Lazy`. | `Application.onCreate` on the main thread only creates the notification channel. |
| #99 | One OkHttp connection pool and dispatcher for both clients. | A token refresh reuses the open connection (no second TLS handshake); fewer threads. |
| #99 | English-only resources (`localeFilters += "en"`). | APK −385 KB (−14%); `resources.arsc` 461 → 77 KB. |
| #99 | `ExerciseFigure`'s disc is drawn from a cached gradient. | No gradient or shader built on each animation frame on Exercise (the screen open longest). |
| #99 | Tooling: `scripts/apk-breakdown.py`, `-PcomposeReports=true`, this folder. | Repeatable measurements for any agent. |
| #100 | `RootViewModel` no longer schedules reminders (duplicate of the app's startup call). | No WorkManager call, and no wait on WorkManager's init lock, on the main thread at launch. |
| #101 | Water look: glass and bubbles drawn with cached brushes (no blur, `RenderEffect` or shaders); panels without glow; no shadow on anything that moves. | Fewer shadows to draw: Today with the dock goes from 9 `dropShadow`s to 4, and none of them moves, so a swipe re-renders no shadow. |
| #101 | Water look per screen (same PR). New costs, all bounded: `RisingBubbles` (18 circles, 3.6 s, only on level-up, title and rank-up, skipped with animations off); screen transitions add a short slide and scale (about 250 ms). The chat send button's glow shows only when it can send. | No new loops; nothing drawn after the effects end. |
| #102 | Obsidian look replaces Water: `Glass.kt` and `Bubbles.kt` removed; panels, chips and buttons are plain fills, gradients and 1dp borders (`Surfaces.kt`); bars and rings 4dp with no glow or bead; the backdrop is one cached radial gradient (no light shafts); motion uses short tweens and critically damped springs. | Removes the `RisingBubbles` effect and the glass sheen and glint passes; fewer draw calls per panel; no bounce or overshoot frames. |
| #103 | System prompts (first-launch notice, daily "Ready for the new day?"). New costs, all small: one DataStore read (`day_start`, one date) alongside the session restore, which Home waits for only if the session is ready first; the daily prompt types about 20 characters (one small `Text` recomposes per character via `derivedStateOf`, other lines don't); Home composes beneath it so Yes shows Home without a load. | No loops; no new library; the prompt is removed from composition once answered. |
| #105 | Day rollover. Tabs reload when they come back into view (`ui/Freshness.kt`: the app returning to the front, a screen on top closing, a page sliding back in), but only if their data is from another day or over 5 minutes old; pages composed beside the current one stay quiet. One lifecycle observer per tab. New manifest receiver `TimeChangeReceiver` (time zone or clock change only; re-arms the two WorkManager jobs). The server's time zone is sent only when it differs from the phone's. | Fewer requests than before: a tab composed again after a swipe used to reload every time, now at most every 5 minutes; nothing new at launch. |
| #106 | Large text and contrast. `rememberStatColumns` measures the stat names and values once with a `TextMeasurer` (again only when they, the font or the font scale change); `ContentWithTrailing` asks its two children for their intrinsic widths (a few extra text measurements per row, during layout only); the week chips in onboarding (`RzChip(compact)`) use `TextAutoSize.StepBased`, which may lay a label out a few times to find the largest size that fits. No new animation, library or background work. | A little more layout work on Status, Awakening, Exercise sets, Titles and the onboarding week; nothing at launch or while scrolling. |
| #107 | Screen readers. Semantics only: merged rows, spoken labels and states, silent bars and rings. New `Modifier.tapAnywhere` (`component/Gestures.kt`), a pointer-input node with no semantics, replaces three full-screen `clickable`s (intro and daily-prompt skip, notice backdrop), so those keep no press state; the chat's long press moved from `combinedClickable` to the same kind of node. The screenshot test writes `talkback/*.txt` (tests only). | No new drawing, animation, library or background work; nothing at launch. |
| #109 | Offline training kept. Sign-out first runs one sync (`PlayerRepository.saveBeforeSignOut`, at most 12 s, only when the person taps Sign out) and shows a saving line meanwhile; sign-in decodes the access token's payload once (`auth/AccessToken.kt`, a Base64 and JSON read) to compare accounts. No new animation, library or background job. | Nothing at launch or while using the app; sign-out can take up to 12 s offline, and the question that follows is the point. |
| #110 | Dialogs in the System look: `SystemDialog` keeps Material's dialog window (`BasicAlertDialog`, `usePlatformDefaultWidth = false`) and draws a `solid` `SystemWindow` with its own margins; the window eases in with `materialize` (220 ms, as notices do), and a primary action keeps its halo. No new library or background work. | One short fade when a dialog opens; nothing at launch or while scrolling. |
| #114 | Reminders follow the streak rules. When the midnight job didn't run, the reminder job builds today's quest before deciding (`QuestRepository.ensureLocalQuest`: the same Room read of past quests and engine run as the midnight job); otherwise it reads one quest, as before. The game config it reads is the app's singleton, already loaded. No new job, library or animation. | Background only, once a day at the reminder time; nothing at launch or in the UI. |
| #117 | Offline days in a row match the server. When the phone builds a quest itself (only when the server has none for the phone's date), it first moves the server's tracks on by the exercises finished offline before that day (`QuestRepository.tracksFor`: one Room read of those sessions and the engine's `applySession` per exercise, the same pure code the quest already runs). | Only on offline days, once per quest built; nothing at launch or in the UI. |
| #119 | Reminders only while signed in. Each reminder job first reads whether a Challenger is signed in (`SessionManager.signedIn()`, one stored-token read); arming or cancelling them after sign-in, setup or sign-out runs on `Dispatchers.IO` from `RootViewModel`, never at a normal launch (the app's `rz-startup` thread does that). | Background only; nothing new on the main thread. |
| #126 | OkHttp's public suffix list left out of the APK (`androidResources.ignoreAssetsPatterns` in `app/build.gradle.kts`, which repeats AGP's default patterns because setting any replaces them). OkHttp reads the list only for cookies and `HttpUrl.topPrivateDomain()`; `HttpClientTest` (core/data) checks both clients keep no cookies. Re-measured the APK and Compose (Baseline, "Now"). | APK 2,362 → 2,320 KB (−42 KB); assets 49 → 8 KB stored. |
| #127 | CI runs the optimised build on an API 35 emulator (`android-device` job, `scripts/android-smoke.sh`): intro to sign-in, a rotation and a stop by Android, failing on a crash or ANR; cold starts and memory go to the job summary. No change to the app. | R8 mistakes on the launch path show up in CI instead of on a phone; every app change gets emulator start-up numbers to compare. |
| #145 | CI's emulator also signs in (`scripts/android-e2e.sh`): the new `e2e` build type is the staging build (R8, not debuggable) with the test sign-in, talking to a local `wrangler dev` at `10.0.2.2:8787` (plain HTTP to that host only, `src/e2e`). It walks a first day (an exercise, the check-in) and every tab, and checks the Worker got the sets, rating and check-in. Never handed to anyone; the app people get is unchanged. | R8 mistakes past sign-in (serialization, Room, WorkManager, every tab's screen) show up in CI instead of on a phone. |
| #130 | A sync's answer is stored in one Room transaction (`WriteTransaction` in `QuestRepository`, Room's `withTransaction`), and so is each action (outbox + quest) and a pain check-in with its rebuilt quest. The network call stays outside. | One disk commit per answer instead of one per write (5 or more), and Today and the dock's pending count hear once per answer instead of once per write. An app stopped halfway keeps the actions to send again (the server answers them again from its receipts, celebrations included), and a set tapped while an answer is stored is never put back to how it was. |
| #135 | Shared files written off the main thread: the data export (`writeText` of the whole JSON) and the share card and rank-up PNGs (`Bitmap.compress` at full quality) ran on the main thread when tapped; `SharedFiles.write` (`core/data/.../files/SharedFiles.kt`) does both on `Dispatchers.IO`. The share folder is also emptied with the phone's data (one recursive delete on sign-out, deletion or another account signing in). | No file write or PNG encode on the main thread; nothing new at startup. |
| #161 | When the app comes to the front (signed in), one WorkManager read of the "sync-now" chain on the IO dispatcher; only a sync waiting out its backoff after a failure is replaced by one that runs now. No new library, animation or background job. | Training done during a long server outage reaches the server as soon as the app is opened, instead of after a backoff that can grow to hours. Nothing on the main thread. |

## Next

1. Measure on a phone with the current test build (cold start, `gfxinfo` while swiping and
   sliding the dock, `meminfo`) and fill in the Baseline rows marked "not measured yet".
2. Items 2 and 3 if the phone numbers show jank.
3. Re-record the baseline profile (`Baseline profile` workflow) after a big change to launch or
   the tabs; compare CI's cold start with the profile on the next runs against the 1,248 ms of
   the last run before it.

## Decisions

- **2026-12-13, English-only resources.** The app's own strings are all English, so only
  English library resources are packaged. Built-in library labels (Compose/Material accessibility
  strings) are now English on phones set to other languages, which matches the rest of the app.
  When the app gets translated, add each language to `localeFilters` in `app/build.gradle.kts`.
- **2026-12-13, hand-written whole-app profile.** Cloud sessions have no device or KVM, so the
  profile can't be generated. Marking all app code hot costs a little install-time compilation
  and disk for code that may not run; replace it with a generated profile when possible.
- **2026-12-13, no stability annotations.** Strong skipping is on (Kotlin 2.x default), so
  unstable parameters compare by instance; add `@Immutable`/`@Stable` only for a recomposition
  problem seen in a trace.
- **Standing rules (CLAUDE.md):** effects stay in the draw phase; loops check
  `loopsAllowed()`; screens never wait for the network (Room + outbox); performance is judged on
  the `staging` build, never on debug.
