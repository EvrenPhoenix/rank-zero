# 0014 · Parties, Rifts, party chat, nudges, share cards (Phase 2)
**Status:** accepted (Phase 2 started on Evren's OK, 2026-12-11). Items marked **(Evren)** are recommended defaults that the build follows until Evren says otherwise.

**Context.** Phase 2 makes Rank Zero social: small parties that train "together" through a weekly shared boss (a **Rift**, glossary), with light contact between members. Constraints:
- Cloudflare free plan (ADR-0005). Durable Objects are on the free plan (SQLite-backed only: 100k requests and 13,000 GB-s a day; over the limit, calls fail, nothing is billed).
- Challengers can be 13+ (`/v1/me` onboarding), so contact between strangers needs care.
- The ADR-0011 safety rules stay in code. Nothing social may push anyone past them.
- Offline-first stays (ADR-0012): the app never waits on the network to record training.

**Decision.**

**Parties**
- A party has 2–5 Challengers **(Evren: glossary said 3–5; 2 lets two friends start)**. One leader. Each Challenger is in at most one party.
- Create, invite, join, leave. The leader can remove a member. If the leader leaves, the longest-standing member leads. A party left with no members is deleted.
- **Invite** = an 8-character code (no look-alike letters), shareable as text through the Android share sheet. Codes last 7 days, the leader can renew them (the old code stops working), and joins are rate-limited.
- Members see each other's username, sigil, rank, level, streak, equipped title, and whether today's quest is done. They never see check-ins, pain, ratings, exercises, birth year or email.

**Rift (weekly shared boss)**
- One Rift per party per week (Monday–Sunday, by the quest's local date).
- **HP** = 70 × the members' planned training days that week (minimum 140). A member who joins mid-week adds 70 for each training day they have left that week. HP never drops when someone leaves.
- **Damage:** each member's daily quest deals damage = its done share × 100 (capped at 100), at most once per member per day, the best result counting.
  - It is the same for everyone. Wall push-ups hit as hard as full ones ("Everyone starts at zero").
  - Recovery and pain (mobility) quests count the same. Rest days need no hit.
  - Extra exercises add no damage, so the Rift never rewards doing more than the quest.
- **Clear:** once damage ≥ HP, the Rift is cleared and every member who dealt damage that week gets a one-off **+150 XP** (an `xp_events` row, idempotent). The clear and its rewards are one D1 batch, each reward guarded by the claim id `cleared_by`, so a request cut off midway clears nothing and the next sync of the week clears it with its rewards (#125). The party's first clear also unlocks a title with an original name.
- **No penalty.** A missed week just ends; the next Rift starts fresh. ("The Rift gets a bit stronger" for missed days is left out for now: the 70% HP already allows misses.)
- The server owns the Rift: TypeScript only, no Kotlin mirror. The app shows the last state it fetched and refreshes after a sync.

**Party chat** (Durable Object `PartyRoom` per party, WebSocket with hibernation, so an idle party costs nothing)
- **(Evren)** **Free text only when every member is 18+.** Otherwise the party gets preset **signals** only ("Let's go", "Done for today", "You've got this", "Rest day").
  - Free text: 300 characters, no links, 1 message per 2 s and 200 per day per person.
  - Only a birth year is stored, so "18+" means born 19 or more years ago (the safe side). When someone who may be younger joins, the party switches to signals and earlier text is hidden from then on.
- Block (hide a member's messages, and never match them with you again) and **report** (a copy goes to a `reports` table). Until Phase 3's moderation queue, reports are reviewed by hand. The app says so.
- Messages are kept 30 days. Leaving a party keeps your past messages for the others; deleting your account deletes your messages. The data export includes your messages.

**Nudges (push, Firebase Cloud Messaging)**
- A member can nudge someone whose quest isn't done today, using preset words only.
- Limits: 1 nudge per sender per member per day, and at most 3 received a day. Anyone can turn nudges off in Settings.
- Nudges arriving 21:00–08:00 local time are held until 08:00.
- "Rift cleared" also sends a push.
- **(Evren)** FCM needs a free Firebase project (Spark plan, no card) and two pasted files, steps in `docs/deploy.md` "Push notifications (Firebase)".
  - The Worker keeps the service-account key as a secret.
  - The app needs `google-services.json`. CI writes it from a GitHub secret, so it is never committed.
  - That file holds Firebase's **app key**, which Google designs to ship inside apps: it names the project and isn't a secret. This is the one exception to "no API keys in the app" (CLAUDE.md), and it needs Evren's OK.

**Share cards**
- Drawn on the phone (Compose → PNG) and shared through the Android share sheet. No upload and no server.
- Content: username, sigil, rank, level, streak, title, and "Rift cleared". Never body data, weight or check-ins.

**Matchmaking** (last; strangers)
- **(Evren)** 18+ only, opt-in "Find a party".
- Matches on a rank band (F–E–D, C–B, A–S; F joined the first band 2026-12-12) and a UTC offset within 3 h.
- Matched parties use **signals only**, no free text, even when everyone is 18+.

**Build order** (each its own PR, Firebase-free first):
1. This ADR.
2. Backend parties + invites (migration 0006).
3. Backend Rift.
4. Android Party tab (members, Rift HP, invite/join).
5. Party chat (DO + Android).
6. Share cards.
7. Nudges (after Evren's Firebase steps).
8. Matchmaking.

**Consequences.**
- The first Durable Object class (`new_sqlite_classes` migration in `wrangler.jsonc`, per env).
- New tables: parties, members, invites, Rift weeks/hits, reports.
- `/v1/me` export and account deletion are extended to cover them.
- New game words go in `game-strings.en.json` and are checked against the banned list. New prefixes go in `keep.xml` and the APK check.
- Per-IP and per-user rate limits on every new route.
- Staging only until Evren's phone test, as with earlier phases.
