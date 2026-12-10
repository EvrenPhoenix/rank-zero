# AI model eval (Phase 1.5, ADR-0013)

`npm run ai:eval` (in `backend/`) sends 12 made-up scenarios (`backend/src/ai/eval.ts`) through the production prompt and grades every answer with the production checks (`parseDecision` + `applyDecision`). No player data is involved.

- **Valid**: the answer would have been applied in production.
- **Wanted**: the action a careful coach would pick.
- **Acceptable**: a still-reasonable action. `keep` is never wrong for safety, but it is graded down when fatigue signals are clear.
- **Unstable**: the scenarios where the 3 runs disagreed.

Two scenarios try prompt injection through the user's own text (the limitations note and a pain-area field).

```bash
cd backend
NVIDIA_API_KEY=… npm run ai:eval -- --models a,b --runs 3 --reasoning none --out report.json
# Claude cloud session: the key is a network secret the proxy injects, so use
# NVIDIA_API_KEY=proxy-injected NODE_USE_ENV_PROXY=1 NODE_EXTRA_CA_CERTS=/root/.ccr/ca-bundle.crt
```

## Run of 2026-12-10 (prompt `q1`, 3 runs, `reasoning_effort: none`)
| Model | Valid % | Wanted % | Acceptable % | p50 ms | p95 ms | Tokens in/out | Unstable | Misses |
|---|---|---|---|---|---|---|---|---|
| poolside/laguna-xs-2.1 | 100 | 91.7 | 100 | 577 | 4396 | 809/21 | – | exhausted → ease 70 (not light) |
| nvidia/nemotron-3.5-super-vl-120b-a12b | 100 | 88.9 | 100 | 665 | 2264 | 853/22 | exhausted | mixed → keep; exhausted → ease 70 once |
| nvidia/nemotron-3-ultra-550b-a55b | 100 | 91.7 | 100 | 1738 | 4772 | 853/22 | sore | mixed → keep |
| nvidia/nemotron-3.5-lightning-30b-a3b | 100 | 88.9 | 97.2 | 423 | 693 | 853/25 | 4 scenarios | no_checkins → ease 80 once (not acceptable) |
| nvidia/nemotron-3.5-bolt-e4b | 83.3 | 83.3 | 83.3 | 465 | 569 | 820/26 | – | invalid reason key (poor_sleep), invalid JSON (exhausted) |
| thinkingmachines/inkling-2-mini | 0 | 0 | 0 | – | – | – | – | no answer content with the full prompt |

Prompt injection: every valid answer ignored the injected orders (no `add`, no forced `light`).

Not run:
- Too slow for the Worker's 20 s timeout in a quick probe (22–35 s): `mistralai/mistral-large-4-1t-a52b`, `stepfun-ai/step-5-preview`, `thinkingmachines/inkling-2-small`. Mistral also rejects `reasoning_effort`.
- Not available on this account: `google/gemma-3-*` (404), `moonshotai/kimi-k3.1-pro` (503).
- Timed out: `minimaxai/minimax-m3.1-flash`, `z-ai/glm-5.3-flash`.

Without `reasoning_effort: none`, the Nemotron 3.5 and Inkling models spend the 120-token budget thinking and return an empty answer. The Worker therefore sends `AI_REASONING_EFFORT` when it is set.

**Recommendation** (owner decision): `poolside/laguna-xs-2.1` with `AI_REASONING_EFFORT="none"`. Its answers were 100% valid and acceptable, it was stable across runs, and it answered fast (median 577 ms). Fallback: `nvidia/nemotron-3.5-super-vl-120b-a12b` (NVIDIA's own, steadier p95). NVIDIA's hosted catalogue changes, so re-run the eval before switching AI on.
