# Roadmap

Each phase ends with: CI green, Worker on staging, an installable build from Actions, README updated, demo notes in `docs/demo/`. Work goes through PRs into `main`.

| Phase | Scope | Status |
|---|---|---|
| **0 · Foundation** | Monorepo, CI, Worker skeleton (health/config) + D1 schema, Android skeleton + design system + intro, signing | **Done** ✅ |
| **1 · MVP (solo)** | Passwordless passkey auth & 32-char recovery keys ([ADR-0016](decisions/0016-passwordless-passkey-auth.md)), Awakening, Status, daily quests, ladders, rule-based progression, XP/stats/ranks (**F–S**), 68 ornamental titles, offline cache + sync, reminders, built-in avatars | **Done** ✅ |
| **1.5 · AI** | NVIDIA model via AI Gateway (if supported), cron + queue generation, validation + safety rules + fallback, check-ins, slipping detection | **Done** ✅ (opt-in AI tuning live on staging; production off; [ADR-0013](decisions/0013-ai-quests.md)) |
| **2 · Parties** | Matchmaking, invites, Rifts (Durable Objects), party chat, nudges (FCM), share cards | **Nearly complete** (parties, weekly Rifts, live party chat, matchmaking, and share cards shipped on staging; FCM nudges parked; [ADR-0014](decisions/0014-parties-and-rifts.md)) |
| **3 · Guilds & dungeons** | Guilds + roles, leaderboards, dungeons, raids, seasons, moderation, R2 uploads | Planned |
| **4 · Growth** | Premium (cosmetic only), AI coach, Health Connect, iOS evaluation, B2B guilds | Planned |
