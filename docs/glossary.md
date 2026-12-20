# Glossary & original-IP rules

All game wording lives in **one file**: `shared/game-config/game-strings.en.json`.
Android generates `R.string.term_*` / `R.string.system_*` from it at build time; the backend imports it.
Change a word there and it changes everywhere.

## Terms

| Concept | Our term | Notes |
|---|---|---|
| The user | **Challenger** | Never "Hunter" or "Player" |
| The game voice | **System** | Generic LitRPG term, kept |
| Onboarding | **Awakening** | Kept by decision |
| Weekly shared party boss | **Rift** | Never "Gate" |
| Group of 2–5 | Party | |
| Large group | Guild | |
| Timed challenge | Dungeon | |
| Huge shared guild boss | Raid | |
| Ranks | F, E, D, C, B, A, S | Kept by decision; F (the starting rank) added by Evren 2026-12-12 |
| Stats | Strength, Endurance, Agility, Vitality | |

## Original-IP guard

`shared/game-config/banned-terms.json` lists words we never use in game wording; a backend test fails the build if any appear.

Things flagged so far, with our alternative:

| Too close to existing work | What we do instead |
|---|---|
| Calling the user "Player" (the System's name for its user in a well-known series) | **Challenger** everywhere, including System lines ("2 minutes today, Challenger") |
| "Hunter", "Gate" | Challenger, **Rift** |
| Blue translucent rounded "notification" boxes with **[BRACKETED]** titles | Near-black matte panels with 16dp corners, a subtle 1dp top-lit edge, one cyan accent, and small-caps labels after a 4dp square — see [ui-direction.md](design/ui-direction.md) |
| A fixed daily quest of 100 push-ups / 100 sit-ups / 100 squats / 10 km run | Adaptive, small quests from a progression ladder; we never use that combination of numbers |
| "Penalty zone" / punishment for missed quests | Recovery quests; the Rift gets a bit stronger; nothing harsh |
| Shadow soldiers / "Arise" / Monarchs / job-change / hidden-class / "instant dungeon" | Not used. Future features need their own names |

When adding a feature, check new names against this list and add new risks here and to `banned-terms.json`.
