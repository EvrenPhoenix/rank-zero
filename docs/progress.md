# Progress log

Newest first. One entry per phase (plus notable mid-phase events).

## Public Beta · `v0.1.0` → `v0.3.0` (2026-12-20 – 2026-12-21)

- **Hardening & Repo Polish** (#171–#173): monotonic rest/hold timers, live block/unblock enforcement on open party chat WebSockets, D1 batching, strengthened proprietary `LICENSE` / `NOTICE` / `THIRD_PARTY_NOTICES.md`, rewritten `README.md` with permanent **Download APK** link, automated `release.yml`, and published **`v0.1.0`**.
- **Passwordless Passkey Auth & 32-Char Recovery Keys** (#175–#177, [ADR-0016](decisions/0016-passwordless-passkey-auth.md)): permanently removed Google Sign-In, magic links, password auth, and temporary dual-password auth (#174); shipped WebAuthn/FIDO2 passkeys via Android Credential Manager, Digital Asset Links (`/.well-known/assetlinks.json`), single-use 32-character recovery keys (160-bit entropy), Account & Security settings, biometric app lock, and published **`v0.2.0`**.
- **Ornamental Titles Redesign** (#178): expanded from 13 to **68 bespoke, natively drawn `Canvas` title frames** across 8 categories and 7 rarities, added the searchable **Title Guide**, interactive preview/equip sheet, inline frames beneath usernames, and retrospective server-side awards.
- **Username Availability & Error Fixes** (#179): removed `"evren"` and substring `RESERVED`/`banned-terms.json` blocking, aligned exact/prefix reservation rules across backend and Android, added HTTP `429` `RateLimited` UI with Retry, added 30s availability cache TTL, and cleared cached entries on cancelled/failed passkey creation. Redeployed staging Worker (`5b66c7a`, run `50789334085`).
- **Release `v0.3.0`** (#180): published as `Latest` (`rank-zero.apk`, 2.9 MB, signed with the official upload key matching live staging `/.well-known/assetlinks.json`).
- **Staging D1 Reset** (run `50797985683`, 2026-12-21): cleared all staging user, auth, passkey, recovery-key, session, title, progression, and social rows while preserving schema, indexes, `d1_migrations`, `CONFIG_KV`, `AI_QUEUE`, secrets, and bindings.

## Phase 2 · Parties: in progress (started 2026-12-11)

Design: [ADR-0014](decisions/0014-parties-and-rifts.md). Evren gave the OK on 2026-12-11 ("Start Phase 2").

**Done**
- **Parties and invites (backend)** (#54): create, join with an 8-character code, leave (the leader hands over), renew the code, remove a member. 2–5 Challengers, one party each. Members see only the game card (username, sigil, rank, level, streak, title, today done/open/rest). Account deletion leaves the party at once; the export includes the membership. Per-user `RL_SOCIAL` limit.
- **Weekly Rift (backend)** (#54, migration 0007): HP = 70 × the members' training days left this week (min 140; a mid-week joiner adds theirs). Each synced daily quest hits once a day for its done share × 100, the same for everyone. A clear gives +150 XP and the "Rift Sealer" title to everyone who hit it, once. Quest XP is now added to stats rather than overwritten, so a bonus written at the same moment is never lost.
- **Party tab (Android)** (#54): a fifth tab between Status and Titles.
  - With no party: create one or join with a code.
  - In a party: the Rift's HP draining in violet (a full cyan-to-violet bar and "Sealed" once cleared), members with today's state, streak and damage dealt, the invite code with the share sheet, a new code and remove for the leader, and leave.
  - Three new screenshots.

- **Party chat (backend)** (#55, migration 0008): one Durable Object `PartyRoom` per party (SQLite, the only kind the free plan has; WebSockets hibernate, so an idle party costs nothing).
  - Free text (300 characters, no links) only when every member is surely 18+; with only a birth year stored that means born 19 or more years ago. Otherwise four preset signals, and earlier text is hidden.
  - 1 message per 2 s and 200 a day per person; retries with the same `clientId` are stored once.
  - Block hides a Challenger's messages (history and live); report keeps a copy for review by hand. Messages are kept 30 days; leaving keeps them, deleting the account removes them; the export includes them.

- **Party chat (Android)** (#55): a "Party chat" window in the Party tab opens the chat.
  - Live while open (WebSocket with a keep-alive ping; reconnects and catches up after a drop).
  - Four signal buttons for every party; a text box only when the party is on text.
  - Your messages show at once ("Sending…", tap to retry if they didn't go).
  - Hold someone's message to report it (four reasons; "a person reviews every report by hand") or block them.
  - Two new screenshots.

- **Share cards (Android)** (#56): a card drawn on the phone and shared as a picture through the share sheet. Nothing is uploaded. It shows your username, sigil, title, rank, level and streak, plus "Rift sealed with my party" when shared from a sealed Rift. Open it from Status ("Share my card") or a sealed Rift ("Share the win"). One new screenshot.

- **Matchmaking** (#56, migration 0009): "Find a party" in the Party tab, for 18+ only.
  - It matches on the same rank band (F–E–D, C–B, A–S) and a UTC offset within 3 hours. It never puts you with someone either of you blocked, or in a party with anyone who may be under 18.
  - It fills an open matched party first, otherwise pairs you with the longest waiter, otherwise you wait (up to 7 days; "Stop looking" any time).
  - Matched parties chat in signals only, and their invite code works for 18+ only.

- **Polish and hardening** (Evren's Duet chat, from 2026-12-12; one small PR at a time, each a line in HANDOFF §4 item 3):
  - The Obsidian "System" look, with dialogs and menus in it.
  - Large text, screen readers, and steppers that say what they count.
  - Day rollover across time zones, and reminders that follow the streak rules and run only while signed in.
  - Offline robustness: nothing lost on sign-out, pain check-ins offline, several offline days in a row matching the server, and one bad action never blocking the sync.
  - Streak and rank milestone fixes.
  - Sessions and celebrations that survive a lost reply (bad signal, app closed mid-request); each synced action is one transaction, and syncs take a third of the database round trips.
  - Reads in a few round trips (party window, status, quests), and a long offline stretch never gets the sync stuck at the free plan's 50 calls per request (#129–#132). An older app survives a newer server's values (#128).
  - Privacy and safety: the export holds everything stored about a Challenger; files shared from the phone go with its data; a damaged settings file can't lock the app; every request field has a size limit; a deleted account says when it can start again (#133–#139).
  - CI: the optimised build runs on an emulator (#127), a changed phone database schema fails the build (#137), the banned-words test also reads the app's UI text (#140), and the actions from outside GitHub are pinned to a commit (#141).
  - The emulator also signs in (#145): an `e2e` build walks a first day and every tab against a local Worker. Its first run found dock tabs with no name for screen readers on a real phone (fixed). The local Worker starts again (#144), and the app ships a baseline profile recorded there (#147).
  - The emulator run now covers the whole first day, a party and its live chat (#148–#152), and found Today still saying "ready" over a finished quest (fixed, #151).
  - Requests that meet at the same moment (#153–#158): joining a party its last member just left, matchmaking when someone joins a party meanwhile, two Challengers taking one name, a double-tapped first sign-in and a sync sent again all answer properly instead of failing with a server error. Rebuilding a day's quest never deletes one the phone's sync has just started, so no set is lost. The Party tab reloads when the server refuses an action.
  - Recovery after an outage (#160–#162): the emulator run does an exercise with the Worker out of reach and checks it arrives once the link is back; a sync waiting out its retry delay starts again when the app comes to the front; party chat messages go after 30 days in a quiet party too, not only when someone posts.

**Next:** UI and experience polish first (Evren, 2026-12-12: "Firebase not yet"). Nudges (build step 7) are parked until Evren sets up the Firebase project and okays its app key; then Phase 2 is complete.

## Phase 1.5 · AI-tuned quests: done; AI live on staging for opted-in players (2026-12-12)

Design: [ADR-0013](decisions/0013-ai-quests.md). PRs #21-#24, merged and deployed to staging with **AI off**.

**Done**
- **Safe decision menu** (#21): the model only picks `keep` / `ease` (70, 80 or 90%) / `light` for a normal quest, plus a whitelisted `ai_reason_*` line. It never writes text the player sees and can never add volume. Strict parsing and checks after applying the decision. Eased (`adapted`) exercises never move progression (TS + Kotlin + 6 new golden vectors).
- **Pipeline** (#22): hourly cron (players at local midnight) → Cloudflare Queue → `tuneQuest`, plus a re-tune after a no-pain check-in. Caps: 2 attempts per player per day and `AI_DAILY_CAP` per day overall; 20 s timeout with 1 retry. The rule quest stays whenever anything fails. Guarded replacement: never touches a quest the player has started. `ai_generations` log (purged with the 30-day cleanup). Migration 0004. Optional AI Gateway.
- **Android** (#23): reads `source` / `adapted`; "System-tuned" marker on Today and exercise cards; "eased sets don't change your stage" note.
- **Model eval** (#24): `npm run ai:eval`, 12 synthetic scenarios including 2 prompt-injection cases; results in [`docs/ai-eval.md`](ai-eval.md). Recommendation: `poolside/laguna-xs-2.1` with `AI_REASONING_EFFORT="none"`.

**Owner decisions (2026-12-11)**
- Model: `poolside/laguna-xs-2.1`, with fallback `nvidia/nemotron-3.5-super-vl-120b-a12b` (#37).
- Staging only, 50 attempts per day, about a week (#37).
- Opt-in "System tuning (AI)" switch, off by default (#36).
- Optimised phone test build `rank-zero-test-apk` (#38).
- New app icon: S monogram, chosen from two concept rounds (#40, `docs/brand/concepts/`).
- Offline, loading and first-day states on Today, Status and Titles (#42).
- "Hairline" UI look: rounded hairline panels, pill buttons, ring rank badge, sans labels (#44).
- Fix: the optimised build dropped game text, so Today showed raw keys like `knee_pushup_name`. Game strings are now kept, CI checks the APK holds all 217, and a missing one reads as plain words (#45).
- Screenshot tests: CI saves pictures of Today, Status, Titles and Intro (artifact `ui-screenshots`) and fails if any screen shows a raw key (#47); Exercise, Check-in and Settings added, and Settings gets a clearer switch and outline buttons (#48). Sign-in, Onboarding and Awakening too, so every screen is pictured and checked (#49).
- "Halo" look replaces Hairline on Evren's call: glowing gradient-edged panels, gradient pill buttons, ring rank badge with an XP arc (#51).
- Screenshot comparison: CI checks every screen against stored pictures, so an accidental UI change fails the build (#53).

**Done by hand (2026-12-12):** the NVIDIA key as the staging secret and *Queues · Edit* on the CI token; the queue is bound (#78) and AI was checked end to end on staging. Production keeps AI off.

**Phone:** opted-in Challengers on staging see the Settings switch and AI-tuned quests; rule quests look the same as in Phase 1.

## Phase 1 · MVP (solo): done, phone-tested (2026-12-10)

All Phase 1 PRs (#11-#16) are merged and deployed to staging. Live state: [`docs/HANDOFF.md`](HANDOFF.md).

**Done**
- **Engine** (PR #11, #15): rule-based quests in TS (authoritative) + Kotlin (offline), golden vectors (190 quest cases). Push starts at **wall push-ups** (0 or partial push-ups). Safety in code: weekly volume ≤110%, one stage at a time after 2 target hits, 1-2 rest days + light days, recovery (70%) and slipping (one small set) after missed training days, pain → gentle mobility, limitations respected, no diet/weight wording.
- **Backend** (PR #12, #13, #15): Google Sign-In (ID-token verification), rotating refresh tokens + JWT access tokens, dev/staging-only magic links via `EmailSender` (log), auth rate limit; profile (13+, built-in avatars), settings (health-data consent), Awakening, status, quests (today + tomorrow, rebuilt when stale), idempotent sync, titles, export, delete + 30-day purge cron. Migrations 0002-0003.
- **Android** (PR #14): Credential Manager sign-in (+ debug test-token sign-in), onboarding, Awakening test + animated result, Today, exercise screen (sets, rest timer, hold timer, ratings, XP), check-in, Status, Titles, Settings (reminder, export, delete, sign out), rank-up sequence + share card, stage-up/title/level dialogs. Offline-first (Room + outbox + WorkManager), local reminders + midnight pre-build. Original avatars and exercise illustrations drawn in code.
- **Verified on staging** (end-to-end script): sign-in → Awakening (partial push-up → wall push-ups 2×5) → today's quest → complete → 120 XP, level 2, streak 1, First Step → idempotent replay → export → no AI route → delete.
- **Re-verified after #15** (2026-12-10, main `f7e9a2a`): same flow, 16/16 checks; tomorrow's pre-cached quest is `normal`, not `recovery`, both right after the Awakening and after completing today.

**Incidents**
- PR #8 hadn't actually fixed the rate-limit test (scripted edit silently matched nothing); it failed the PR #12 deploy. Fixed for real in #13.
- E2E found tomorrow's pre-cached quest showing "recovery" while today was still in progress. Fixed in #15 (`asOf`, `generated_on`).

**Owner actions**
- ✅ Android OAuth client created in Google Cloud (`app.rankzero.android.debug`, upload-key SHA-1) on 2026-12-10, so Google Sign-In works with the Deploy staging APK.
- Test the APK on the phone (`docs/demo/phase-1.md`) and give the OK for Phase 1.5.

**Not in Phase 1 (by design):** AI (Phase 1.5), push notifications (Phase 2), avatar uploads (R2, Phase 3).

## Phase 0 · Foundation ✅ (done 2026-12-08)

**Done**
- Private repo `EvrenPhoenix/rank-zero`, monorepo layout, secret guards (pre-commit hook, custom scanner, gitleaks in CI).
- Backend: Hono Worker with `/health` (DB check + `features.ai`), `/v1/config` (ETag, KV override), `/openapi.json`; D1 migration 0001 (17 Phase 1 tables); per-IP rate limit on all routes (120/min); AI guard (`requireAi`) + AI switched off everywhere; 70 tests in the Workers runtime.
- Shared: single game-strings file (Challenger, Rift), progression config, level-curve golden vectors, banned-terms guard, generated OpenAPI.
- Android: AGP 9.5 multi-module app, original dark design system, animated Awakening intro, Status preview, Room + Retrofit offline-first config, Hilt, R8 release, signing from CI secrets. Kotlin + TS pass the same vectors.
- CI: PR checks (secrets, backend, Android tests + lint + debug APK). Staging deploy + signed AAB on merge. Manual production deploy.
- **Staging live** (free plan, test data only): https://rank-zero-api-staging.assistant-service.workers.dev. Worker `rank-zero-api-staging`, D1 `rank-zero-staging` (17 tables, migrated by CI), KV `rank-zero-config-staging`. Verified: `/health` ok with `features.ai:false`, no Worker secrets (no NVIDIA key), no AI routes, live per-IP 429s.
- CI on merge to `main`: tests → D1 migrations → deploy → smoke test; signed release AAB (upload key) + staging-pointed debug APK.
- Upload signing key generated; backup in owner's private Drive folder "Rank Zero - Signing Key (PRIVATE)".
- Milestones 1–6 + tracking issues #2–#7. PRs #1 (foundation), #8 (rate-limit test fix).

**Incidents**
- First staging deploy stopped at `npm test`: the rate-limit test assumed no 60 s window rollover. Fixed in #8 (assert ≥N pass and one 429 within two windows).

**Open (optional)**
- GitHub Project board (can't be created from a Claude session; milestones + issues cover the roadmap).
- Rotate the NVIDIA test key before going public.

**Deviations from plan**
- Kotlin 2.4.21 instead of 2.5 (Hilt). Robolectric UI tests/lint run in CI only (Maven Central rate-limited the dev container).
