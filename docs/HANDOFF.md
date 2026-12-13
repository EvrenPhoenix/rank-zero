# HANDOFF: read this first (updated 2026-12-12: Phase 2 built except nudges; Evren parked Firebase to focus on UI and experience first; staging AI still waits on 2 manual steps by Evren)

A new Claude session continues from here with no memory of the previous one.
Read this file, then `CLAUDE.md` (working rules), then `docs/progress.md`. HANDOFF updates go through PRs like everything else (never pushed straight to main).

## 1. Project and phase
**Rank Zero**: original fitness RPG for Android ("Everyone starts at zero."). Real workouts as daily quests, XP/stats, ranks E→S; later parties, guilds, Rifts, dungeons. Owner: **Evren** (GitHub `EvrenPhoenix`), often on a phone: keep summaries short.
Monorepo: `android/` (Kotlin/Compose), `backend/` (Cloudflare Worker, Hono, D1, KV), `shared/` (game config, test vectors, OpenAPI), `docs/`.
**Current phase: Phase 2 (Parties), started on Evren's OK 2026-12-11 ("Start Phase 2"). Design: ADR-0014; build order and PRs in section 3a. Steps 1–6 and 8 are merged and on staging (#54–#56). Only step 7 (nudges via FCM) is left. On 2026-12-12 Evren said "Firebase not yet. At first we will improve the UI, and experience.", so it is parked: work on UI/UX (section 4 item 3) and don't ask about Firebase until Evren brings it back. After that, Phase 2 is done: phone test, then wait for Evren's OK on Phase 3.** Phase 1.5 (AI-tuned quests): built; Evren decided on 2026-12-11 (section 8). Staging AI is configured but inert until Evren adds the NVIDIA key and the Queues permission.** Evren gave the OK on 2026-12-10 ("build it carefully, to a high standard"). Design: **ADR-0013** (`docs/decisions/0013-ai-quests.md`). Phase 1 is done (merged, deployed, phone-tested; button responsiveness fixed in #19). The phone test build is now the optimised `rank-zero-test-apk` (#38).

## 2. Merged to `main` and deployed to staging
- Phase 0 foundation (PRs #1, #8, #9).
- Phase 1: #11 quest engine, #12 backend API, #13 rate-limit test fix, #14 Android app, #15 pre-generated quest fix (migration 0003), #16 Phase 1 docs + phone checklist (`docs/demo/phase-1.md`). All merged 2026-12-10; Deploy staging green.
- Staging E2E re-run after #15 (main `f7e9a2a`): 16/16 checks (sign-in → profile → settings → Awakening with a partial push-up → wall push-ups → tomorrow pre-cached as `normal`, not `recovery` → complete quest → 125 XP, level 2, streak 1, title → idempotent replay → export → no AI route → delete).
- **Latest test APK (Phase 2: Party tab, Rift, party chat, share cards, Find a party)**: Deploy staging run 48836074549 (main `bed7eb0`), artifact `rank-zero-test-apk`, https://github.com/EvrenPhoenix/rank-zero/actions/runs/48836074549/artifacts/16550694603 (download the zip, install `app-staging.apk` over the old app).
- **Older Phase 1.5 test APK** (optimised, signed with the upload key; GitHub delivers it as a ~2 MB zip holding `app-staging.apk`, ~2.5 MB, which is expected for the R8 build): Deploy staging run 48795511124 (main `2a58c22`: Phase 1.5 + AI opt-in #36 + model fallback #37 + optimised build #38 + S monogram icon #40 + offline/first-day states #42 + Hairline UI look #44 + game-text fix #45 + screenshot-driven polish #48/#49 + Halo look #51; AI still off on staging until section 8 items 3 and 4), artifact `rank-zero-test-apk`, https://github.com/EvrenPhoenix/rank-zero/actions/runs/48795511124/artifacts/16529120483 (expires about 2027-01-10; a newer Deploy staging run on main also works). Fallback if it misbehaves: the debuggable `rank-zero-debug-apk` from the same run, https://github.com/EvrenPhoenix/rank-zero/actions/runs/48795511124/artifacts/16527108709.

## 3. Phase 1.5 PRs
| PR | What | State |
|---|---|---|
| #21 | ADR-0013 + safe decision menu (`backend/src/ai/decision.ts`, `prompt.ts`), `adapted` exercises never change progression (TS + Kotlin + vectors), `ai_reason_*` strings | merged |
| next | Pipeline: provider client (`ai/client.ts`, OpenAI-compatible, optional AI Gateway), `ai/tune.ts`, hourly cron + queue consumer (`jobs/ai.ts`), check-in re-tune, migration 0004 (`ai_generations`, `quest_exercises.adapted`), API `source` + `adapted`, docs (deploy "Switching AI on", security) | #22 merged (`ec2b52b`) |
| next | Android: `QuestDto.source` + `QuestExerciseDto.adapted` (defaults keep old servers working), offline quests marked `rules_local`, "System-tuned" marker on Today + exercise cards, `adapted_note` on the exercise screen, tests | #23 merged (`09a9eff`) |
| next | Model eval: `npm run ai:eval` (`backend/src/ai/eval.ts`, 12 synthetic scenarios incl. 2 prompt-injection ones), optional `AI_REASONING_EFFORT` (sent only when set), results + recommendation in `docs/ai-eval.md` | #24 merged |

## 3a. Phase 2 PRs (ADR-0014 build order)
| Step | What | State |
|---|---|---|
| 1-2 | ADR-0014 + backend parties and invites (migration 0006, `/v1/party*`, `RL_SOCIAL`), Firebase steps in `docs/deploy.md` | #54 |
| 3 | Backend Rift (migration 0007, `services/rift.ts`, hits recorded in `/v1/sync`, `rift` in the party view): HP, equal damage, clear +150 XP and the `rift_sealer` title | #54 |
| 4 | Android Party tab (`feature/party/Party.kt`, `PartyRepository`): Rift HP, members (today done/open/rest, damage dealt), invite code + share sheet, new code, join by code, leave, remove; 3 screenshots | #54 |
| 5a | Party chat backend: Durable Object `PartyRoom` (SQLite, WebSocket hibernation, 30 days), `/v1/party/chat` (+ `/ws`, `/{id}/report`), `/v1/blocks`, migration 0008; text only when every member is surely 18+ (birth year 19+ years ago), else signals | #55 |
| 5b | Party chat on Android: "Party chat" window in the Party tab opens `feature/party/PartyChat.kt` (`ChatRepository`: REST + OkHttp WebSocket, ping 25 s, reconnect 2→30 s); signals row, text box only in text mode, hold a message to report/block; 2 screenshots | #55 |
| 6 | Share cards: `feature/share/ShareCard.kt` drawn on the phone and shared as a PNG (`ui/shareImage`, FileProvider cache): your username, sigil, title, rank ring, level, streak, plus "Rift sealed with my party" from a sealed Rift. From Status ("Share my card") and the Party tab's sealed Rift ("Share the win"); 1 screenshot | #56 |
| 7 | Nudges via FCM: parked by Evren (2026-12-12, UI first); later needs "Firebase done" and OK on the Firebase app key | parked |
| 8 | Matchmaking (migration 0009, `services/match.ts`, `POST/DELETE /v1/party/match`, `matchingSince` on `GET /v1/party`): 18+ opt-in "Find a party"; same rank band (E–D, C–B, A–S) and UTC offset within 3 h; never with a block either way or a party with anyone who may be under 18; fills an open matched party first, else pairs with the longest waiter, else waits up to 7 days. Matched parties chat in signals only and their invite code is 18+ only. Android: "Find a party" window, "Stop looking"; 1 screenshot | #56 |
| 6 | Share cards (on-device image, share sheet) | |
| 7 | Nudges via FCM (needs Evren's Firebase steps, section 8 item 4) | |
| 8 | Matchmaking (18+, signals only) | |

## 4. Next steps, in order
0. Done (2026-12-12): the GitHub Actions billing block ended when Evren made the repo public; #74–#80 were merged with green CI.
1. Done: #24 merged; Deploy staging green for #23 and #24 (2026-12-10).
2. Done: check-in bug fixed in #26 (Save closes at once, sync no longer cancels itself, staging Worker placed next to D1). Verified on staging: phone `/v1/me` 3 s → 0.2 s, `/v1/quests` 3.4 s → 0.2 s.
   - Staging E2E re-run on 2026-12-10, main `5d17a4a`: 20/20 checks.
     - Same flow as before, plus: API returns `source: rules` and `adapted: false`.
     - A no-pain check-in syncs in 0.83 s and keeps the rule quest (AI off).
     - Completing the quest (11 ops) syncs in 2.6 s.
3. **Ongoing UI polish with Evren's "Claude Duet" chat** (Evren's ask, 2026-12-10). Evren said: "Don't ask for ok. Just automate."
   - Keep making small, mergeable improvements (UI and everything else), each through its own PR. Merge once CI is green.
   - After each one, send a short report to the Duet session: what changed, what to improve next, and what's needed from Evren. Use `send_message` to the session that last messaged you from the Duet chat. It reviews and replies.
   - Latest ask (2026-12-12, session `session_01MCZvRHUsFMZbbYMQL6b8Xn`): "Please keep improving the app's UI on an ongoing basis." Send reports there until a newer session writes.
   - Still Evren's call: anything costing money or outside the repo. (Phase 2 started on Evren's OK, 2026-12-11.)
   - Done so far:
     - #29: new app icon (`docs/brand/`) and the "System" look (`SystemFx.kt`).
     - #30: Today opens on one "Next up" action, with a rank/XP/streak HUD and a "+N XP" pop.
     - #31: check-in scales show words.
     - #33: finish card after each exercise ("+N XP" pop, "Next: <exercise>" straight into the next one, "Quest complete" line).
     - #34: Status pass (bars charge up, next-rank goal with progress, number tiles, "Stage x of n").
     - #42: offline, loading and first-day states (a "No connection" window with Try again on Today, Status and Titles; a day-one System line; "x of n unlocked" on Titles).
     - #45: game text kept in optimised builds (raw keys like `knee_pushup_name` on Today); CI checks the APK holds all 217 game strings.
     - #47: screenshot tests: CI artifact `ui-screenshots` (Today x5, Status, Titles x2, Intro) and a check that no visible text looks like a key.
     - #48: screenshots for Exercise, Check-in and Settings too (16 shots, all with the raw-key check); Settings: a visible switch (`RzSwitch`, also in onboarding), outline buttons, reminder labels moved to strings.xml.
     - #51: **Halo look** (Evren switched from Hairline after trying it): gradient-edged glowing panels, gradient pill buttons, ring badge with XP arc, gradient bars, dot labels, round figure discs. Wording fix kept.
     - #49: screenshots for Sign-in, Onboarding (5 steps) and Awakening (incl. result): 25 shots, every screen covered. Polish from them: outline buttons as tall as primary ones, stepper value centred, a ring marks the picked sigil, Back is an outline button.
     - #53: screenshot comparison: every shot is checked against a stored half-size PNG (`app/src/test/screenshots/`), so an accidental UI change fails CI. Fonts were already identical locally and on CI; the Today greeting now takes a fixed hour in tests. Re-record command in CLAUDE.md.
     - #66: title, level and stage notices are Halo overlays (glowing window over a dimmed screen, Back or tap outside closes) instead of a plain Material dialog; a new title can be equipped right there ("Equip title"). Shots 33–34.
     - #67: Today lists what's left under "Then" and finished exercises under their own "Done" label; Exercise shows its figure in a Halo disc, says which set comes next during rest, buzzes when rest ends, and scrolls to "How did that feel?" after the last set.
     - #68: the check-in's 1–5 scales span the window with both ends named ("Drained … Charged"); "Update" opens with the saved answers (the quest now carries `checkin` answers, set at once offline) instead of the defaults.
     - #69: Status's next-rank goals show how far along they are ("4 / 6" for level and best streak) and name exercise goals plainly ("Squat: 10 reps in one set").
     - #70: Party member rows tag your own row ("Leader · You"), and a leader removes someone through a ⋮ options menu instead of a "Remove" on every row (new `RzIcon.MORE`; rank badges stay in one column). The invite date follows the phone's locale.
     - #71: Settings' daily reminder changes at once on +/− (it used to wait for a server round trip per tap); the save waits until the taps settle (0.8 s, one request, a newer tap cancels an older save) and the saved time comes back if it fails. A line explains the reminder only nudges on days the quest isn't done.
     - #72: Settings warns when notifications are off for the app while a reminder is set ("Turn on notifications" opens the phone's notification settings; re-checked on return), and turning a reminder on asks for the notification permission once on Android 13+, as onboarding does. Shot 35.
     - #73: the System tuning (AI) switch moves at once with a "Saving…" line while the server records the choice, and goes back if it can't (it used to sit still for a round trip). One change at a time.
     - #74: the Awakening result puts the starting stats in their own "Your stats" window instead of loose bars under the starting-point window.
     - #74 (also): accessibility. Bottom tabs are `selectable` in a `selectableGroup` (TalkBack says which tab is selected), and `RzChip` takes a `role`: pick-one chips (check-in scales and pain, Awakening walk/jog and push-up picks) are radio buttons in a group, and the exercise rating chips are buttons.
     - #89: new tab bar (Evren's ask, 2026-12-12): a floating Halo dock (pill panel, cyan-to-violet edge, violet glow) with a glowing lens behind the current tab, and the five sections now swipe left/right (one `HorizontalPager`, `navigation/TabDock.kt`); the lens glides with the finger. Content fades out above the dock. Back on another tab returns to Today. `SwipeTabsTest` covers swipe, tap and Back; new shot 38. Then, on Evren's feedback, new icons for Today (quest diamond), Party (three Challengers), Titles (crown) and Settings (gear), Status unchanged, and spring motion: pages slide and settle on soft springs, the icon pops, and the lens stretches like a bubble between sections.
     - #90: tab dock redesign (Evren: "still not sleek", after a web search of current tab bars: iOS 26 Liquid Glass, Material 3 Expressive, bubble bars). Dark-glass capsule lit from above; resting tabs show only their icon; the current tab opens into a glowing cyan-to-violet bubble (the primary button's gradient) with icon + name side by side. The bubble glides and stretches between tabs with the swipe, names fade in only when mostly open. Custom `Layout`, driven by the pager position in layout/draw only. New shot 39 (mid-swipe).
     - #91: new app icon "XP Ring" (Evren: "a perfect app icon", researched and decided by Claude while Evren slept): a bold white-to-cyan S (S rank) inside a violet-to-cyan XP ring that is nearly full, with a glowing head; deep indigo background without the grid. Adaptive layers inside the 66dp safe zone, a monochrome layer for themed icons, a cropped `ic_notification` for the status bar, and a 512 Play icon. Concepts and research: `docs/brand/concepts/README.md`.
     - #92: performance pass (Evren: "run smoothly without consuming unnecessary compute"). Looping animations stop when nobody sees them: still `ExerciseFigure`s (Today's list) no longer run a loop, pages the pager keeps ready off screen get `LocalOnScreen = false` (figures and pulsing status lights pause), and loops stop with the phone's animations off (`loopsAllowed()` in SystemFx). The backdrop gradient is cached (`drawWithCache`). Checked and already lean: lifecycle-aware flows, chat socket only while its screen is started, 6-hourly network-only sync, light startup, 9 KB game config. Possible next step: a generated Baseline Profile (needs a device or emulator).
     - #93: compact Settings (Evren: "show only the setting's name and its control, with a small i info button"). Each setting is one row: name, an "i" that unfolds its description below (cyan while open), then its switch, stepper or chevron. Reminder = a switch plus a compact Time stepper; Download, Sign out and Delete are chevron rows. Because the AI data note is now behind the "i", turning System tuning or Personalisation on asks first in a dialog that shows the full note (turning off is instant). New shot `40-settings-info`.
     - #94: home screen redesign (Evren: "make it sleek and cool, paying attention to every detail"). Today now opens with a spaced-caps hello over the Challenger's name and an amber streak pill; the HUD's XP bar runs to the right edge with the XP count above it. The System card shows a progress ring (new `ProgressRing`, green with a tick when done) beside the line and "1 of 4 done"; the rest-day and done notes sit in that card (the second card is gone). Next up gets a stronger glow and a pip per set; the rest of the quest is one "Quest log" card with inset dividers, chevrons and ticks; check-in is full width, and once saved it's a green pill with Update. Detail fix everywhere: the label dot's glow now lines up with the text below it.
     - #95: Status, Titles and Party polish (Evren: "classy and sleek, with every detail checked"). Status: level and XP on one line over the bar, one-line stats (name, bar, number) under a divider, checklist circles for the next rank, equal-height tiles, ladders with the track in small caps over the exercise. Titles: a rarity crest per card, Equip / Equipped pills, dimmer text while locked. Party: calmer intro text, status rows that line up with labels (`SystemStatus` now matches `SystemLabel`), chat at the 20dp margin with a round send button (`RzIcon.SEND`). Ladder bars lost their glow (it blurred the steps). New review tool: `FullPageShots` draws every screen 2400dp tall (`-Pscreenshots.full=true`).
     - #96: Exercise and Check-in polish. Exercise: numbered steps with a hanging indent, the sets in one window (a round mark per set: green tick when done, cyan number for the current one), "+15 s" and "Skip" as equal outline buttons, rating chips across the full width. Check-in: each question's label shows the chosen answer ("Energy · Good"), with the scale grouped under it.
     - #97: First-run polish. One step header for onboarding and Awakening (`StepProgress`: small caps over the segmented bar). Onboarding: sigils in even rows of six, the week on one line (`RzChip(compact)`), the reminder as Settings-style rows, the consent box on the window's edge with the whole line tappable. Awakening: full-width counters (`Stepper(wide)`), a centred result title, the starting point laid out like the Status ladders. Sign-in: the brand centred above, the sign-in window at the bottom. Intro: 20dp margins and a full-width Begin button. Rank-up: a solid full-screen card at the 20dp margins, old stats quiet and new ones bright, Share and Continue as a matching pair.
     - #98: Slide along the tab dock (Evren: "slide the tab bar too… EXTREMELY smooth. Bubble."). A finger on the dock moves the pages and the bubble after it (a 50 ms ease each frame, so even a jump glides), the bubble lands exactly under the finger (`DockGeometry.positionAt`, the inverse of the layout), swells a little while held, ticks as it crosses each section, and lifting settles on the section under the finger with the page spring. Taps still work (the slide starts past touch slop). Test: `SwipeTabsTest` slides to Settings and back to Party.
     - #99: Android optimisation plan + pass (Evren: a folder where any agent plans Android optimisation and keeps it updated; then optimise). New `docs/android-optimisation/` (README, living PLAN, MEASURE) with pointers in CLAUDE.md and a new `AGENTS.md` for Codex. Pass: whole-app baseline profile, startup housekeeping off the main thread, one OkHttp connection pool, English-only resources (APK 2,712 → 2,327 KB), cached Exercise disc gradient; tools `scripts/apk-breakdown.py` and `-PcomposeReports=true`. Next: measure on a phone (PLAN "Next").
     - #100: Optimisation plan item 4: `RootViewModel` no longer schedules reminders on the main thread at launch (the app already does it from the same cache off the main thread). Item 5 (R8 `-repackageclasses`) marked "needs device": it can only fail at runtime in the R8 build.
     - #101: New look, "Water" (Evren: "clear water bubbles animations, and sleek"). Research and direction in `docs/design/water-ui.md`; design system rebuilt: deep-water backdrop, clear glass panels, droplet and glass buttons, clear bubble tab, water bars and rings, bubble discs, glass chips, switch and steppers, rise-in motion (`WaterMotion`). Also per screen: screens rise in and sink away, celebration notices release a short rise of bubbles, rank-up on deep water (shared image gets its own water), glass chat bubbles and pills, droplet send button, water share card, light bead on the rest timer.
     - #102: CLAUDE.md tab-dock description updated for the Water look.
     - #88: the level-up notice says a System line under "Level N" ("Your work adds up. Keep climbing.", new `system_lines.level_up` in `game-strings.en.json`); it was the only notice with no words.
     - #87: Awakening's exercise figure sits in the Halo disc like on Exercise (it floated low in an empty box), and its pick-one answers (Zero / Only part of one, Walk / Jog) are two equal halves like the check-in's.
     - #86: Party member rows: "Done today" is green like every other "done", the check and flame no longer touch their text, and today / streak / damage each wrap as a whole on narrow phones ("Dealt 200" used to split over two lines).
     - #85: the check-in's "Any pain today?" No / Yes are two equal halves across the window (were two small chips on the left), lined up with the 1–5 scales and easier to hit.
     - #84: Today's "Check-in saved" uses the drawn check too, so no typed ✓ is left in the app.
     - #83: the rest timer has "+15 s" next to Skip (the ring grows with it; TalkBack: "Rest 15 seconds longer"), a timed hold that was the last set no longer starts a rest before "How did that feel?", and a new shot 37 shows the rest state.
     - #82: Sign-in opens with the app icon itself (Evren's monogram on its glow, in the panels' rounded-square shape with the Halo edge) instead of a dim rank-F tile.
     - #81: Exercise says where it sits in the quest ("1 / 4" in the header, read as "Exercise 1 of 4"), done sets show a drawn check (was a typed ✓), and sets still to come are dimmer than the one to do now.
     - #80: screenshots show a true first day (Rank F, Lv. 1, 0 / 100 XP) and the F → E rank-up (new shot 36); the rank-up screen falls back instead of crashing on a rank it doesn't know.
     - #79: rank F (Evren, 2026-12-12): the new starting rank below E, in a dim slate; E comes at Level 2 (first rank-up celebration). Players who were E keep it (ranks never drop). Migration 0011 rebuilds `player_stats` so `rank` can hold F (default F); matchmaking puts F in the first band (F–E–D). Config, engine tests, API, app enum and docs updated.
     - #78: staging gets the `AI_QUEUE` producer and consumer (queue `rank-zero-ai-staging`, created 2026-12-12; the CI token has Queues Edit). The `NVIDIA_API_KEY` secret was added the same day, so System tuning runs on staging for players who switch it on.
     - #77: Settings has two AI switches (Evren, 2026-12-12): "System tuning (AI)" sends only recent quests and check-ins; "Personalisation" under it also sends goals, limitations and the note. Personalisation needs System tuning and goes off with it (server: `PUT /v1/me/ai-personal`, `ai_personal_at`, migration 0010; ADR-0013 updated).
     - #76: the rank badge is a tile (Evren's pick from four options, 2026-12-12): a rounded square with the panels' corners, a rank-tinted fill, a soft glow, and an edge that fills clockwise with XP. Every screen with a badge was re-recorded.
     - #75: Party's "Join with a code" field cleans what's typed or pasted (capitals, no spaces or dashes; a pasted invite message gives its code), counts "x / 8", and Join turns on only with a full code.
     - #65: quests carry `checkedIn` (server: EXISTS on `checkins`; app: set at once by the offline check-in op). Today shows "✓ Check-in saved · Update" instead of the check-in button, and the done card stops asking for a check-in.
     - #64: Onboarding and Awakening show "Step x of n" with a segmented bar (was a faint "1 / 5") and a full-width Continue next to Back; Sign-in opens with the E ring, "RANK ZERO" and the tagline above the sign-in window.
     - #63: the Status window is labelled "Profile" (Evren picked a neutral word on 2026-12-12 after asking for "Player", which `banned-terms.json` bans; "Challenger" stays the game word).
     - #62: Party tab: no doubled gaps (Spacers on top of the window's 12dp spacing); a running search comes first; "With friends" label instead of a second "Party"; invite code field types capitals, no autocorrect, keyboard Go joins (`RzTextField` takes `keyboardOptions`/`keyboardActions`).
     - #61: amounts say "8 reps" (plurals) on Today, Exercise and Awakening; one `BackHeader` (48dp back button that TalkBack reads as "Back") on Exercise, Check-in (new: it had no way back on screen) and Party chat.
     - #60: Settings privacy split into "Your data" (one short line, "Read more" for the rest, Download my data) and "Account" (Sign out, Delete). The AI switch keeps its full text: it is the consent.
     - #59: one header style on every tab (`ui/ScreenHeader.kt`: Today greeting, Status, Party, Titles with "x of n unlocked", Settings); Today's quest date reads "FRI, DEC 11" (`friendlyDate`, phone's language); the Status window is labelled "Challenger" so "Status" isn't said twice.
     - #58: Titles show how close each locked title is ("4 / 7" with a bar; the server sends `progress`), a rarity tag on every title, and locked titles sorted by closeness.
   - Ideas queued: more experience polish found in the screenshots (e.g. Exercise and Check-in flow, empty Party states).
4. Decisions done (2026-12-11):
   - #36: AI opt-in (migration 0005, Settings switch).
   - #37: staging laguna + nemotron fallback, cap 50, `AI_ENABLED="true"`, inert without the key.
   - #38: optimised test APK.
   - #40: new app icon, the S monogram Evren picked from two concept rounds (`docs/brand/concepts/`).
   - #44: "Hairline" UI look Evren picked from three directions (`docs/brand/ui-concepts/`): rounded hairline panels, pill buttons, ring rank badge.
5. Done (2026-12-12): AI on staging verified end to end. Queue bound in #78, `/health` shows `"ai":true`. A throwaway account (deleted after) opted in to both switches and sent a no-pain check-in; the queue ran laguna in 475 ms (615 tokens in, 17 out), logged an `ai_generations` row (`applied`, `keep`, `ai_reason_steady`) and the quest came back `source: ai`.
   - Then about a week of Evren's own testing; production stays off.

## 5. Setup facts
- **Tests**: `cd backend && npm ci && npm run lint && npm run typecheck && npm test && npm run openapi:check && npm run vectors:check`. Android (JDK 21, SDK platform 37.1 at `/opt/android-sdk` if installed; set `sdk.dir` in `android/local.properties`): `cd android && ./gradlew :core:domain:test :core:data:testDebugUnitTest :app:assembleDebug`.
- **Compiling Android in a Claude cloud session.** The container has no Android SDK. Install it once (a few minutes):
  - Download the cmdline-tools zip from dl.google.com to `/root/android-sdk/cmdline-tools/latest`.
  - Run `sdkmanager "platforms;android-37.1" "build-tools;37.0.0" platform-tools`.
  - Write `sdk.dir=/root/android-sdk` to `android/local.properties` (git-ignored).
  - `./gradlew :app:compileDebugKotlin` then works.
  - Robolectric tests and lint usually fail here with 429s from Maven Central, so CI runs them.
- **CI** (`.github/workflows/`): `ci.yml` on PRs/main (secret scan, backend, Android tests + lint + debug APK); `deploy-staging.yml` on push to main (Worker deploy + JWT secret if missing + smoke test; signed AAB + upload-key-signed debug APK); `deploy-production.yml` manual (type `deploy production`; production D1/KV don't exist yet: ask Evren first).
- **Staging**: https://rank-zero-api-staging.assistant-service.workers.dev (Cloudflare account `43f672781197cf875864f0ec7e414d98`, free plan). D1 `rank-zero-staging`, KV `rank-zero-config-staging`. AI is **off** (`AI_ENABLED=false`, no NVIDIA key on the Worker).
- **Secret names only** (values never in git or chat): GitHub Actions `CLOUDFLARE_API_TOKEN`, `RZ_UPLOAD_KEYSTORE_BASE64`, `RZ_UPLOAD_KEYSTORE_PASSWORD`. Worker secret `JWT_SECRET` (created by CI). Local `backend/.dev.vars`: `NVIDIA_API_KEY`, `JWT_SECRET` (git-ignored; recreate from `.dev.vars.example`). Signing-key backup: Evren's private Drive folder "Rank Zero - Signing Key (PRIVATE)".
- **Access from a Claude session**: git push via the session proxy; REST API via `gh api` (worked on 2026-12-10; fallback `curl https://api.github.com/...` with `Content-Type: application/json` on POST/PUT). No GraphQL, no Actions secrets. Cloudflare via the Cloudflare MCP connector.
- **Staging E2E without Google** (settings need 2-6 training days (`shared/game-config/rules.json`), e.g. `[1,2,3,4,5]`; 7 days → 400): `POST /v1/auth/magic-link` for a throwaway email → read the token from Workers logs (Cloudflare API `POST /accounts/{id}/workers/observability/telemetry/query`, filter `$metadata.service = rank-zero-api-staging`, logs lag ~2 min) → `POST /v1/auth/magic-link/verify` → exercise the API → `DELETE /v1/me` to clean up. Send a User-Agent header from scripts (Cloudflare blocks Python's default).

## 6. Google Sign-In
- Google Cloud project **`rank-zero-517304`**, consent screen External, **Testing** (only test users; publishing needs Evren's OK).
- **Web client ID** (public, already configured in `backend/wrangler.jsonc` and `android/app/build.gradle.kts`): `580909247682-214gqddllth5o1qhb86kt6fjnk6780jk.apps.googleusercontent.com`.
- **Android OAuth client: created by Evren 2026-12-10**: client ID `580909247682-ce1197ddrqcp8eqk6ct5u57p55uafrgf.apps.googleusercontent.com`, package `app.rankzero.android.debug`, SHA-1 `D6:C5:95:C7:5F:23:4C:8F:C1:BB:3A:D3:62:E7:E8:88:35:5E:9D:88` (upload key; CI signs debug builds with it). No app or Worker config uses this ID: Google matches the Android client by package + SHA-1, and the app/Worker keep using the Web client ID. A release client (`app.rankzero.android`, same SHA-1) doesn't exist yet: needed only for release builds.
- **Test users** on the consent screen: two of Evren's accounts (see the consent screen; addresses deliberately not in the repo). Never use Evren's main address for testing or anywhere in the repo.

## 7. Decisions and gotchas (details in `docs/decisions/` and `CLAUDE.md`)
- Original IP only: **Challenger** (never Hunter/Player), **Rift** (never Gate); banned-terms test; all game wording in `shared/game-config/game-strings.en.json`.
- Safety rules are code (ADR-0011): 0/partial push-ups → **wall push-ups**; weekly volume ≤110%; one stage at a time after 2 target hits; rest + light days; recovery 70% / slipping one set after missed training days; pain → gentle mobility; no diet/weight wording. Engine changes: update TS + Kotlin, run `npm run vectors`, review.
- Work only through PRs into main (no branch protection on the free plan); merge with `rebase` after CI is green. Ask Evren before anything that costs money, needs a payment method, is hard to undo, or makes something public. Cloudflare free plan only; **R2 not enabled**.
- Kotlin pinned 2.4.21 (Hilt), compileSdk 37.1, `backend/.npmrc` legacy-peer-deps. Robolectric's `nativeruntime-dist-compat` jar is rate-limited (429) from Claude sessions, so **app UI tests and lint only run in CI**.
- Verify scripted edits (a `str.replace` that matches nothing fails silently; PR #8's "fix" changed nothing). Rate-limit tests must tolerate 60 s window rollover.
- NVIDIA key must be rotated before going public (Evren).

## 8. Phase 1.5 decisions (Evren, 2026-12-11)
Decided (went with the recommendations):
- **2. Model:** `poolside/laguna-xs-2.1`, reasoning `none`; fallback `nvidia/nemotron-3.5-super-vl-120b-a12b` (#37).
- **5. AI on:** staging only, `AI_DAILY_CAP="50"`, about a week (#37). Production stays off.
- **6. Privacy:** opt-in "System tuning (AI)" switch, off by default, with the approved text (#36). Before real users: check NVIDIA's API terms on data retention and training use (not legal advice).
- **7. Faster test build:** `rank-zero-test-apk`, R8-optimised, same package and key (#38).

Still needs Evren, by hand:
1. **Phone test** of the latest test APK (section 2): Today, the finish card, Status, Save check-in, Settings, and the Party tab (two accounts: create/join, Rift, chat, share card, Find a party).
2. **Item 3, fresh NVIDIA key:**
   - On build.nvidia.com (signed in), open **API Keys**, generate a new key and copy it. Never paste it into a chat.
   - Cloudflare dashboard → **Workers & Pages** → `rank-zero-api-staging` → **Settings** → **Variables and Secrets** → **Add**.
   - Choose type **Secret**, name `NVIDIA_API_KEY`, paste the key, and save/deploy. From a computer instead: in `backend/`, run `npx wrangler secret put NVIDIA_API_KEY --env staging`.
   - Back on build.nvidia.com, **delete the older keys**: the one used for the model eval and the one shared in a chat earlier.
   - Optional: remove the eval key's network secret (host `integrate.api.nvidia.com`) from the Default Claude cloud environment's settings.
3. **Item 4, Cloudflare token:**
   - Cloudflare dashboard → **My Profile** → **API Tokens** → find the token whose value is the GitHub secret `CLOUDFLARE_API_TOKEN` → **Edit**.
   - Under **Permissions**, add **Account · Queues · Edit**, then **Continue to summary** → **Update token**.
   - The token value doesn't change, so nothing changes in GitHub.

Until both 2 and 3 are done, staging AI stays off on its own: `/health` shows `"ai":false`, and the Settings switch is hidden.
4. **Firebase project for party nudges (parked by Evren on 2026-12-12: "Firebase not yet"; don't ask until Evren brings it back):** steps in `docs/deploy.md` "Push notifications (Firebase)". Also Evren's OK on ADR-0014's one exception: Firebase's app key ships inside the app (Google designs it to; it isn't a secret).
5. **ADR-0014 defaults marked (Evren)** (parties of 2–5; free-text chat only when all members are 18+; matchmaking 18+ with signals only): the build follows them unless Evren says otherwise.
