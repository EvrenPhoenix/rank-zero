# 0003 · One game-strings file + original-IP guard
**Status:** accepted (Phase 0)

**Context.** Owner wants all game wording in one place, easy to rename; IP must be original.

**Decision.** `shared/game-config/game-strings.en.json` holds every game term and System line. Android generates string resources from it at build time (`GenerateGameStringsTask`); the backend imports it and serves it in `/v1/config`. Plain UI strings stay in Android `strings.xml`. `banned-terms.json` + a backend test block borrowed terminology. Renames: Hunter → **Challenger**, Gate → **Rift**; "Player" is also banned.

**Consequences.** Keys are stable forever; only values change. Localization later = `game-strings.<lang>.json`.
