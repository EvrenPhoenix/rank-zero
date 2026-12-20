# Product spec (summary)

Source of truth for *what* we build. Terminology follows [glossary.md](glossary.md).

## Positioning
The fitness RPG for people who've quit before. Starts truly small, adapts daily, and uses party accountability. Never punishes; shrinks the ask when a Challenger slips.

## Core loop
1. **Awakening** (onboarding): intro ("You have been chosen. Prove what you are."), age gate 13+, health-data consent, profile, goals, limitations, days/week, Awakening test (push-ups, squats, core, walk/jog; "0" and "partial" allowed), starting stages + stats, Rank F (with Rank E at Level 2; ranks F–S), safety note.
2. **Status**: avatar (built-in set until R2), username, level, rank badge, XP bar, title, STR/END/AGI/VIT, streak, rest days left, dungeons cleared.
3. **Daily quests**: reset at local midnight; usually Push / Legs / Core / Cardio; progression ladders; tap-to-complete sets, rest timer, Easy/Okay/Hard rating; optional check-in (energy, soreness, sleep, pain).
4. **AI quest engine** (Phase 1.5) with hard safety rules in code: ≤10% weekly volume increase, ≤1 stage up and only after hitting target consistently, 1–2 rest days/week that keep the streak, pain → no progression + lighter/mobility + rest/professional advice, no diet/calorie/weight targets. Deterministic fallback.
5. **XP, stats, ranks, titles**: XP per exercise + full-quest bonus + capped streak multiplier; ranks need real milestones (server-configurable); rank-up sequence + share card; titles.
6. **Missed days**: small recovery quest, never double volume.

## Decided defaults
- Streak day kept at ≥ 75% of the day's quest (rest days and completed recovery quests count).
- Level curve: XP to next level = round(100 × L^1.5).
- Package ID `app.rankzero.android`; local daily reminders (optional FCM party nudges parked).

## Social (Phases 2–3)
Parties of 2–5 with a weekly **Rift** (shared boss HP), guilds with roles, dungeons F–S, raids, seasonal events, trust & safety (report/block, moderation queue, rate limits, plausibility checks), account deletion + data export.

## Monetization (later)
Free core loop. Premium = AI coach, more parties, bigger guilds, analytics, cosmetics. Never pay-to-win.
