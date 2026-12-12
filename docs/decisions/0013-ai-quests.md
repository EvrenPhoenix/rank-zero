# 0013 · AI-tuned quests (Phase 1.5)
**Status:** accepted (Phase 1.5)

**Context.** Phase 1.5 adds an AI model (NVIDIA, OpenAI-compatible API) that adapts daily quests to how the Challenger is actually doing (check-ins, ratings, recent days). ADR-0011's safety rules are code and must stay unbreakable: the AI may never add volume, speed up progression, override pain/missed-day handling or write diet/weight advice. Cloudflare free plan only (ADR-0005); AI is off on deployed Workers until the owner switches it on (ADR-0010).

**Decision.** The rule engine stays the source of every quest. The AI only **chooses from a closed menu of safe adjustments** to the rule quest; strict validation then applies it, and anything invalid falls back to the rule quest.

- **When:** only for `normal` quests (training days that aren't recovery, slipping, pain or rest). Every other kind is rules-only: no AI call, no quota used.
- **What the AI can return** (strict JSON, schema-validated):
  - `action`: `keep` | `ease` | `light`.
    - `keep`: the rule quest unchanged.
    - `ease`: every strength exercise scaled to `easePercent` ∈ {70, 80, 90} of the rule amounts (min 1 per set; sets never added). The quest stays `normal`; its exercises are marked **adapted**.
    - `light`: the day becomes the rules' light day (mobility flow).
  - `reasonKey`: one key from a whitelist (`ai_reason_*` in `game-strings.en.json`) shown as the System's line. **No free text from the model ever reaches the player**, so original-IP terms, the banned-terms test and "no diet/weight wording" keep holding.
- **Adapted exercises never change progression** (neither up nor down): `applySession` ignores them, in TS and Kotlin, covered by golden vectors. So an eased day can't count as a target hit and can't drag the prescription down. XP and streak work as usual (completion is measured against what was prescribed that day).
- **Validation** (`backend/src/ai/validate.ts`) rejects: invalid JSON or schema, unknown action or reason, an `easePercent` outside the set, `light` on a day where it isn't allowed, and any result whose volume would exceed the rule quest. A rejection is logged and the rule quest is kept.
- **Inputs to the model** (minimum needed, no identity): goals, limitations (+ the Challenger's short note, sent as quoted data), training days, the rule quest, the last 7 days (kind, completion, ratings), recent check-ins (energy, soreness, sleep, pain area). No user ID, name, email or birth year. The note and pain area are untrusted text; prompt injection can at most pick another safe menu item.
- **Pipeline:** an **hourly cron** enqueues users whose local day just started (and whose quest for today is still untouched) on a **Cloudflare Queue** (free plan: 10,000 ops/day ≈ 3,300 jobs/day); a **check-in** also enqueues today. The queue consumer builds the rule quest, calls the model, validates, and replaces the stored quest only if it is still untouched and the player's state hasn't changed (else the rule quest stays). `ensureQuest` never waits for the AI: the app always gets a quest at once.
- **Limits and cost:** at most 2 AI generations per user per day, a global daily cap (`AI_DAILY_CAP`), 20 s timeout, 1 retry, then fallback. Every attempt is recorded in `ai_generations` (status, model, latency, tokens, reject reason; no prompt or answer text) for monitoring and the caps. Calls go through **AI Gateway** (custom provider, free) when `AI_GATEWAY_URL` is set, for logs, caching and a spend view; otherwise directly to `AI_BASE_URL`.
- **Off by default:** nothing is enqueued or called unless `isAiEnabled` (AI_ENABLED="true" + `NVIDIA_API_KEY` secret). No new public route calls the AI; `requireAi` still guards any future one.

**Consequences.**
- Quests gain `source` (`rules` | `ai`) and exercises gain `adapted` in the API; the app shows a small "System-tuned" line with the reason. Older APKs ignore the new fields.
- New D1 migration (0004): `ai_generations`, `quest_exercises.adapted`.
- Model choice is made with an offline eval script (`npm run ai:eval`: fixed scenarios → validity rate, latency, chosen actions) run with a test key; the chosen model is the `AI_MODEL` var.
- **Owner decisions before AI runs anywhere deployed:** pick/confirm the model, rotate the NVIDIA key and store it as a Worker secret (and/or in AI Gateway), set `AI_ENABLED="true"` for staging only, and accept that check-in/limitation data is sent to the model provider (privacy note in `docs/security.md`).

**Owner decisions (2026-12-11).**
- **Opt-in, off by default.** A Challenger switches on "System tuning (AI)" in Settings (`PUT /v1/me/ai-tuning`, stored as `player_settings.ai_tuning_at`, migration 0005). The cron, the check-in trigger and `tuneQuest` itself skip everyone else (`not_opted_in`), so nothing about them is sent to the provider. The switch is only shown where AI is live (`/v1/me` → `aiAvailable`), or while it is still on, so it can always be switched off.
- **Personalisation, a second opt-in (owner decision 2026-12-12).** Under System tuning, "Personalisation" (`PUT /v1/me/ai-personal`, `player_settings.ai_personal_at`, migration 0010) lets the model also see goals, limitations and the Challenger's note. Without it the model sees only recent workouts, ratings, streak, training days and check-ins (goals and limitations go as empty lists, the note as ""). It can only be switched on while System tuning is on, and switching System tuning off clears it.
- **Model:** `poolside/laguna-xs-2.1` with `AI_REASONING_EFFORT="none"`; fallback `nvidia/nemotron-3.5-super-vl-120b-a12b` (`AI_FALLBACK_MODEL`) when the primary fails (`docs/ai-eval.md`).
- **Staging only, `AI_DAILY_CAP="50"`, about a week** of own testing. It goes live there once the fresh NVIDIA key is a staging secret and the queue exists (`docs/deploy.md` "Switching AI on").
- Before real users: check NVIDIA's API terms on data retention and training use.
