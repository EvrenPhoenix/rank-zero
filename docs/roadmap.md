# Roadmap

Each phase ends with: CI green, Worker on staging, an installable build from Actions, README updated, demo notes in `docs/demo/`. Work goes through PRs into `main`.

| Phase | Scope | Status |
|---|---|---|
| **0 · Foundation** | Monorepo, CI, Worker skeleton (health/config) + D1 schema, Android skeleton + design system + intro, signing | **Done** ✅ |
| **1 · MVP (solo)** | Google Sign-In (+ dev-only magic link), Awakening, Status, daily quests, ladders, rule-based progression, XP/stats/ranks/titles, offline cache + sync, reminders, built-in avatars | **Done** ✅ |
| **1.5 · AI** | NVIDIA model via AI Gateway (if supported), cron + queue generation, validation + safety rules + fallback, check-ins, slipping detection | **Built; decisions made 2026-12-11.** Staging AI (opt-in, 50/day) goes live once the key + queue exist (ADR-0013) |
| **2 · Parties** | Matchmaking, invites, Rifts (Durable Objects), party chat, nudges (FCM), share cards | **In progress** (started 2026-12-11, [ADR-0014](decisions/0014-parties-and-rifts.md)) |
| **3 · Guilds & dungeons** | Guilds + roles, leaderboards, dungeons, raids, seasons, moderation, R2 uploads | |
| **4 · Growth** | Premium (cosmetic only), AI coach, Health Connect, iOS evaluation, B2B guilds | |
