# CLAUDE.md: working on Rank Zero

> **New session? Read [`docs/HANDOFF.md`](docs/HANDOFF.md) first**: current state, open PRs and exact next steps.

Rank Zero is a fitness RPG for Android ("Everyone starts at zero."). Monorepo: `android/` (Kotlin/Compose), `backend/` (Cloudflare Worker), `shared/` (contracts, game config, test vectors), `docs/`.
Read `docs/progress.md` first (where we are), then `docs/architecture.md` and `docs/decisions/`.

## How we work (owner's rules)
- **Phase by phase.** Finish a phase → run, test, commit, push, short summary with "how to try it on my phone" → **wait for the owner's OK** before the next phase. Roadmap: `docs/roadmap.md`.
- **Always via PRs into `main`** (no branch protection yet, see ADR-0008). Conventional commits, small and focused.
- **Ask first** before anything that costs money, needs a payment method, is hard to undo, or makes something public.
- **Cloudflare free plan only.** R2 is NOT enabled. Production resources don't exist yet.
- Keep summaries short; the owner is often on a phone.
- **Screenshots with every UI change** (Evren, 2026-12-13: they judge the UI from screenshots and install builds only when they want). Add the full-size shots (`app/build/outputs/screenshots/`) of every changed screen, with a one-line caption each, as a new section at the top of the private artifact "Rank Zero screenshots" (slug `f81199e3-bcf9-40d2-9ae5-113b73e6f8c9`; republish with its files kept, one folder per PR such as `s103/`), and send its link with the summary.
- Update `docs/progress.md` (and this file if conventions change) at the end of every phase.

## Secrets (never commit, never paste in chat)
- `backend/.dev.vars` (git-ignored) for local; `wrangler secret put` for deployed; GitHub Actions secrets for CI.
- The Android app must never contain API keys. Only the Worker calls the AI.
- Run `./scripts/install-hooks.sh` once; the pre-commit hook + CI block `nvapi-…`, private keys, keystores.
- Before every commit also check: `git diff --cached | grep nvapi-` must be empty.
- `secrets/` (git-ignored) may hold local signing files; the owner's backup is in their private Google Drive folder "Rank Zero - Signing Key (PRIVATE)". Never share it.

## AI safety (staging/production)
- Production: AI is OFF (`AI_ENABLED="false"`, no `NVIDIA_API_KEY` secret). Staging: switched on by the owner (2026-12-11): laguna + nemotron fallback, `AI_DAILY_CAP="50"`, **opt-in players only**; goals, limitations and the note go to the AI only with the second opt-in, Personalisation. It is live only once the NVIDIA key secret and the AI queue exist (`docs/deploy.md` "Switching AI on").
- Any route that can call the AI must use `requireAi` (`backend/src/ai/guard.ts`): AI on + signed-in user + per-user `RL_AI` limit. A test checks production keeps AI off and staging stays on the chosen model with a low cap.
- Hard progression safety rules live in code; the AI can never override them.

## Game engine (Phase 1)
- Rules: ADR-0011. TS `backend/src/domain/game` is authoritative; Kotlin `android/core/domain/.../game/Engine.kt` mirrors it for offline days. Change both, then `npm run vectors` and review the diff (CI runs `vectors:check`).
- Safety rules are code, not config: weekly volume ≤110%, one stage at a time after 2 target hits, rest/light days, recovery 70% / slipping one set after missed training days, pain → mobility, limitations respected, no diet/weight wording.
- Push starts at wall push-ups for 0 or partial push-ups. Never change that without the owner.
- Ranks F, E, D, C, B, A, S: everyone starts at F, E comes at Level 2 (Evren, 2026-12-12). Ranks never drop.

## Parties (Phase 2)
- Design: ADR-0014. Parties of 2–5, one per Challenger, invite codes (8 symbols, no look-alikes, 7 days). Members see only the game card, never check-ins, pain, birth year or email.
- Rift (weekly shared boss) rules are server-only TypeScript (no Kotlin mirror): equal damage per quest (done share × 100), extra exercises add nothing, no penalties.
- Strangers and minors: free-text chat only when every member is 18+ (only a birth year is stored, so `ADULT_YEAR_GAP` = 19 years), matchmaking 18+ with signals only. Every social route has the per-user `RL_SOCIAL` limit.
- Matchmaking rules live in `backend/src/services/match.ts` (rank band, UTC offset within 3 h, blocks, 18+ via `services/age.ts`); matched parties (`parties.match_band` set) chat in signals only.
- Party chat lives in the `PartyRoom` Durable Object (`backend/src/do/party-room.ts`, SQLite-backed: the only kind on the free plan); rules are checked in `services/chat.ts` before anything reaches it. Durable Object bindings must be repeated per env in `wrangler.jsonc` (the `migrations` list is inherited).

## Android app
- Flow: intro → sign-in → onboarding → Awakening → tabs (Today, Status, Party, Titles, Settings). `navigation/RootViewModel` decides from session + `/v1/me`. System prompts (Evren, 2026-12-13; `feature/intro/`): signed out, the intro is a System notice ("You have been chosen to become a Challenger." … "Do you accept?") with No / Yes; Yes shows Begin Awakening (→ sign-in), No types a goodbye and closes the app (`finishAndRemoveTask`). On Home, the first time the app comes to the front each local day, `DayStartPrompt` asks "Ready for the new day?" over it (Home loads beneath); Yes reveals Home, No (or Back) closes the app and the next open asks again. The day is the phone's local date read at each `ON_START`, stored as the last Yes in `core/data/.../system/DayStart.kt` (`needsDayStart`: ask only when today is after it, so a date going back never asks twice); finishing onboarding/Awakening or Yes on the intro counts as today's Yes. The tabs are pages of one `HorizontalPager` in a single nav destination (`TabsRoute`, `navigation/TabDock.kt` `SwipeTabs`): swipe, tap the floating tab dock or slide a finger along it (a dark capsule; resting tabs are icons, the current one opens into a raised pill with an accent edge and its name, which glides and stretches slightly with the swipe and carries no shadow; Evren's ask 2026-12-12, Obsidian look 2026-12-13; sliding along the dock moves the pages and the pill after the finger, `DockGeometry` keeps the pill under it, 2026-12-13); Back on another tab returns to Today. Exercise, Check-in and Party chat are routes on top.
- **Optimisation plan:** before any Android change read `docs/android-optimisation/PLAN.md` (the living performance plan shared with Codex via `AGENTS.md`), and update it in the same PR whenever you measure something, fix an item or add a cost (startup work, a new animation, library or background job). How: that folder's `README.md`; measuring (APK breakdown, Compose reports, device commands): `MEASURE.md`.
- Offline-first (ADR-0012): every action updates Room at once + goes into the outbox; `SyncWorker` replays; pending ops are re-applied over server answers. Day rollover (#105): tabs reload with `OnReturn` + `Freshness` (`ui/Freshness.kt`: back into view on a new day or after 5 minutes); the server's time zone follows the phone's (`PlayerRepository.syncTimezone` → `PUT /v1/me/timezone`, which never touches the plan); Today builds its quest on the phone whenever the server has none for the phone's date; reminders use `ReminderScheduler.delayUntil` (real time across DST) and `TimeChangeReceiver` re-arms them after a zone or clock change. Values sent to the server are formatted with `Locale.ROOT` (Latin digits). Game config ships as assets copied from `shared/game-config` (`CopyGameConfigTask`).
- "System" look, **Obsidian** style (Evren, 2026-12-13: "serious UI, but very sleek and classy", replacing Water, which felt like "a water park"; direction, tokens and history in `docs/design/ui-direction.md`, read it before UI work; keep it original, nothing borrowed from any series' System windows): near-black backdrop with a faint cool light from the top (`systemBackdrop`), matte panels with a crisp 1dp edge lit at the top (`SystemWindow`, 16dp corners; `emphasis` for the one panel that matters most: cyan edge and faint glow; `solid` for windows over content), surfaces from `component/Surfaces.kt` (`Modifier.panel`, `outline`, `selectedFill`, `primaryFill`), solid cyan primary button with dark text (`GlowButton`, 14dp corners) and outlined secondary (`LineButton`), the tab dock's raised pill with an accent edge, tile rank badge whose edge fills with XP (`RankBadge(progress)`; Evren's pick 2026-12-12), 4dp bars and rings, panel labels in spaced caps after a 4dp accent square, exercise figures in matte discs (`framed`). One accent (cyan); glow only for emphasis; no glass, bubbles, droplets or particles. Motion in `theme/Motion.kt` `RzMotion` (enter 220 ms, press, release): quick, no overshoot, nothing bounces; screens opened on top slide up and fade in. `dropShadow` only on the emphasised panel, primary buttons, rank badges, the sign-in mark and the dock; nothing that moves carries a shadow. No cut corners. Effects in `core/designsystem/.../component/SystemFx.kt` (backdrop, windows that ease into place, typed System lines, haptics, status readout). Keep effects in the draw phase (no per-frame recomposition); they follow the phone's remove-animations setting. Looping animations must check `loopsAllowed()` (on screen per `LocalOnScreen`, which the tab pager sets for off-screen pages, and motion allowed) and run no loop otherwise. App icon: "XP Ring" (2026-12-12), a bold S inside an XP ring that is nearly full; the launcher drawables `ic_launcher_*.xml` (+ `ic_notification.xml` for the status bar) are the source of truth, and `docs/brand/concepts/build.js` writes `mark.svg`, `icon-background.svg` and the 512 Play icon from the same numbers (`docs/brand/concepts/README.md`).
- Screenshots: `ScreenshotTest` (Robolectric native graphics) draws every screen (Intro (asking, accepted, declined), daily prompt (asking, declined), Sign-in, Onboarding, Awakening, Today, Exercise, Check-in, Status, Party, Party chat, share card, Titles, Settings (with a description open), tab dock (still and mid-swipe), title, level-up and rank-up notices) from `Samples` and saves PNGs to `app/build/outputs/screenshots/` (CI artifact `ui-screenshots`). It also fails if visible text looks like a key (`a_b`), and compares each shot at half size with the stored PNG in `app/src/test/screenshots/` (rendering is identical locally and on CI). After an intended UI change, re-record with `./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*' -Pscreenshots.record=true`, look at the changed PNGs and commit them; on a mismatch CI's artifact also holds `diff/` (changes in red) and `new/` (shots to commit). To see below the fold, `./gradlew :app:testDebugUnitTest --tests '*FullPageShots*' -Pscreenshots.full=true` draws every screen 2400dp tall into `screenshots/full/` (review only, never compared); `--tests '*LargeTextShots*' -Pscreenshots.large=true` draws them with 200% text into `screenshots/large-text/` (review only; look there after changing a row or button). Nothing drawn may read the clock (Today's greeting takes `hour`; chat times take a `zone`, UTC in shots). Screens split into `XScreen(vm)` + stateless `XContent(state)` so they can be drawn.
- Large text (#106; Android lets people set 200%): no word may break across lines. A row with an action at its end (button, tag) uses `ContentWithTrailing` (`component/Layouts.kt`), which never squeezes either side below its longest word and moves the action below when both can't fit; stat rows of one group share `rememberStatColumns`; tags beside a name go in a `FlowRow`; keep "Lv. 4", "Rank E" and "Stage 1 of 8" whole with `\u00A0` (strings and code). Small text is never dimmer than `TextFaint` (WCAG AA, 4.5:1, on every surface).
- Game strings are generated in `core:designsystem`, so outside `term()` etc. use its R (`app.rankzero.core.designsystem.R.string.term_party`, as the Party tab label does).
- Game wording via `ui/GameText.kt` (`R.string.system_*`, `ex_*`, `title_*`, `term_*`). Plain UI strings in `app/src/main/res/values/strings.xml`.
- Google Sign-In: Web client ID is public config; Android client needs package + SHA-1. CI signs debug APKs with the upload key (SHA-1 `D6:C5:…:9D:88`), so test with the **Deploy staging** artifact `rank-zero-test-apk` (build type `staging`: R8-optimised like release, same package `app.rankzero.android.debug` and key; `rank-zero-debug-apk` is the debuggable fallback).

## Original IP
- All game wording lives in ONE file: `shared/game-config/game-strings.en.json` (Android generates `R.string.term_*`/`system_*`/`ex_*`/`title_*` from it).
- Terms: **Challenger** (never Hunter/Player), **Rift** (never Gate). Banned list: `shared/game-config/banned-terms.json` (enforced by a backend test). Flag anything that feels close to an existing series and propose an original alternative (`docs/glossary.md`).

## Commands
```bash
# backend
cd backend && npm ci && npm run lint && npm run typecheck && npm test
npm run openapi            # regenerate shared/openapi/openapi.json (CI checks it's current)
npm run cf-typegen         # after editing wrangler.jsonc
npm run dev                # local Worker on :8787
# android (JDK 21, SDK platform 37.1)
cd android && ./gradlew :core:domain:test testDebugUnitTest :app:lintDebug :app:assembleDebug
```

## Gotchas
- Kotlin pinned to **2.4.21** (Hilt can't read 2.5 metadata); compileSdk **37.1**; Robolectric runs at sdk=35 (ADR-0007).
- `backend/.npmrc` has `legacy-peer-deps=true` (npm 10 crash on Vitest optional peers).
- Progression rules exist in TS and Kotlin: change both and update `shared/test-vectors/` together.
- D1 migrations are append-only; never edit a shipped one.
- Rate-limit bindings and other non-inheritable bindings must be repeated per env in `wrangler.jsonc`. Limits use fixed 60 s windows: tests must not assume no rollover.
- Testing live per-IP limits from a Claude cloud session: egress IPs rotate per connection, so reuse one connection (one `curl` with many URLs).
- Claude sessions can't write GitHub Actions secrets or use GraphQL (no Projects v2); the owner adds secrets.
- Staging: https://rank-zero-api-staging.assistant-service.workers.dev (Cloudflare account `43f672781197cf875864f0ec7e414d98`).
- Game wording is looked up by name (`getIdentifier`), which resource shrinking can't see: `app/src/main/res/raw/keep.xml` keeps `term_*`/`system_*`/`ex_*`/`title_*`, and CI builds the optimised `staging` APK and runs `scripts/check-apk-game-strings.sh` on it. New game-string prefixes must be added to both.
- **Verify scripted edits.** A Python `str.replace` that matches nothing fails silently (that's how PR #8 "fixed" nothing). Rewrite whole files or `assert old in s`, and grep for the new code before claiming a fix.
- Maven Central often answers 429 to Claude cloud sessions (Robolectric's `nativeruntime-dist-compat` jar). Fix, local only: put an init script in `~/.gradle/init.d/` that adds `https://maven-central.storage-download.googleapis.com/maven2/` first via `beforeSettings { dependencyResolutionManagement.repositories.maven { url = uri("…") } }`. Then app UI tests, screenshots and lint run locally.
- Cloudflare blocks Python's default urllib user agent on workers.dev; send a User-Agent in scripts.
- D1 sits in one region (staging: ENAM); staging pins the Worker there with `placement.region`. Many sequential D1 queries from a far colo = seconds of latency. Never make a screen wait for the network: write to Room + outbox and let `SyncWorker` send it.
- Staging E2E without Google: request a magic link, read the token from Workers logs (Cloudflare API `workers/observability/telemetry/query`, filter service `rank-zero-api-staging`; logs lag ~2 min), then delete the test account.
