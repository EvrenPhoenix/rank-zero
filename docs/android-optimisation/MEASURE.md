# How to measure

Measure the **optimised** build (`staging`: R8 and resource shrinking like release, not
debuggable). Debug builds are several times slower and say nothing about real performance.

Some things can be measured in a cloud session (no phone, no KVM, so no emulator), some by CI's
emulator job; the rest
need a real device. Write down which build, which device and the date with every number.

## In a cloud session (no device)

| What | How |
|------|-----|
| APK size and where it goes | `cd android && ./gradlew :app:assembleStaging`, then `python3 scripts/apk-breakdown.py android/app/build/outputs/apk/staging/app-staging*.apk` (dex, resources, assets, native libs, method and class counts, baseline profile present or not). |
| What R8 kept | `android/app/build/outputs/mapping/staging/` (`usage.txt` = removed, `seeds.txt` = kept by rules). |
| Library weight | `./gradlew :app:dependencies --configuration stagingRuntimeClasspath`. |
| Compose stability (what can't skip) | `./gradlew -PcomposeReports=true :app:compileStagingKotlin --rerun :core:designsystem:compileReleaseKotlin --rerun` (`--rerun` compiles every file: an incremental build reports only the files it recompiled), then read `android/app/build/compose-reports/*-composables.txt` and `android/core/designsystem/build/compose-reports/` (search for `restartable` without `skippable`, and `unstable` params). |
| Work on the main thread at startup | Read `RankZeroApplication.onCreate`, `MainActivity.onCreate` and what `RootViewModel` creates; anything with disk, network, JSON or WorkManager there is a candidate to move off the main thread. |
| Visual safety | `./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'` must stay green (it compares every screen with the stored shots). |

## On an emulator (CI)

CI's "Android (optimised build on an emulator)" job (`android-device` in `.github/workflows/ci.yml`)
runs on every pull request that changes the app and on every push to `main`. It builds the
staging APK against the staging server, signs it with a throwaway key and runs
[`scripts/android-smoke.sh`](../../scripts/android-smoke.sh) on an API 35 emulator. GitHub's Linux
runners have KVM, and minutes are free for this public repo. The job fails on a crash or ANR while
the script:

- answers the intro (Yes, Begin Awakening) and reaches sign-in;
- turns the screen sideways and back, and reopens the app after Android stopped it.

It writes three things to the job summary: the first launch, the median of 5 cold starts without
compiled code and the median with the baseline profile, plus memory on sign-in. Screenshots of
each step, logcat and the emulator's log are in the `android-smoke` artifact.

Emulator times only compare builds with each other: the GPU is software and the CPU is shared.

The same job then signs in (#145): the `e2e` build type is the staging build (R8, not debuggable)
with the test sign-in, talking to a local `wrangler dev` (`scripts/ci-start-worker.sh`) that the
emulator reaches at `10.0.2.2:8787`. [`scripts/android-e2e.sh`](../../scripts/android-e2e.sh) sets
up a Challenger there (`scripts/e2e-challenger.sh`), signs in, does today's first exercise and the
check-in, opens every tab and checks the Worker got them. Its screenshots are in the same artifact.

### Recording the baseline profile

The `Baseline profile` workflow (`.github/workflows/baseline-profile.yml`; run it from the Actions
tab, and it runs by itself on a PR that changes the recording) starts the same Worker and emulator
and runs `./gradlew :app:generateBaselineProfile` with the `:baselineprofile` module: two passes of
Macrobenchmark's `BaselineProfileRule` on the e2e build without R8 (`nonMinifiedE2e`), one from
launch to Today (also the startup profile, which R8 uses to lay out the dex) and one through an
exercise, the check-in and every tab. It only uploads the profiles (artifact `baseline-profiles`):
look at them, then commit them to `android/app/src/main/generated/baselineProfiles/`, where every
build type picks them up and R8 rewrites them to the final names. Re-record after a big change to
what launch or the tabs run. With a device on `adb` and a local Worker, the same works locally:
`./gradlew :app:generateBaselineProfile -Pandroid.testInstrumentationRunnerArguments.email=<email
from scripts/e2e-challenger.sh>`.

The script works with any device on `adb`: `scripts/android-smoke.sh <signed staging apk> [out
dir]`. It uninstalls the app first, so never run it on a phone whose Rank Zero data matters.

## On a device (needs the owner or a connected phone)

| What | How |
|------|-----|
| Cold start | `adb shell am force-stop app.rankzero.android.debug && adb shell am start -W -n app.rankzero.android.debug/app.rankzero.android.MainActivity` (read `TotalTime`; take the median of 10). |
| Baseline profile effect | `adb shell cmd package compile -r bg-dexopt app.rankzero.android.debug` (uses the shipped profile) versus `adb shell cmd package compile -m verify -f app.rankzero.android.debug` (none), then cold start each. |
| Jank | `adb shell dumpsys gfxinfo app.rankzero.android.debug reset`, use the screen (swipe the tabs, slide along the dock, scroll Today), then `adb shell dumpsys gfxinfo app.rankzero.android.debug` (janky frames %, 90th/99th percentile). |
| Deeper traces | Perfetto (`adb shell perfetto ...` or the Android Studio profiler) for main-thread work, GC and frame timelines. |
| Memory | `adb shell dumpsys meminfo app.rankzero.android.debug` (PSS, Java heap, graphics) after using every tab. |
| Battery and background | `adb shell dumpsys jobscheduler | grep rankzero` (WorkManager jobs and constraints); `adb shell dumpsys batterystats --charged app.rankzero.android.debug`. |
| Generated baseline profile | Needs a Macrobenchmark module run on a device or a Gradle-managed device with KVM; the hand-written `app/src/main/baseline-prof.txt` is the stand-in until then (see PLAN). |

Low-end check: an old or small phone (2–3 GB RAM, Android 8–10) with Developer options →
"Profile HWUI rendering" on, swiping between tabs and opening Exercise.
