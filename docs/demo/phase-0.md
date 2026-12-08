# Phase 0 demo notes

## On your phone
1. GitHub → **rank-zero** → **Actions** → latest **CI** run (or **Deploy staging** run on `main`) → **Artifacts** → `rank-zero-debug-apk` → download → unzip → open the `.apk`.
2. Allow "install unknown apps" for your browser/Files app when Android asks.
3. Open **Rank Zero (debug)**.

## What to look at
- Splash: the zero mark on black.
- **Intro:** black → the System window opens with a flowing cyan/violet edge → "You have been chosen." / "Prove what you are." type out → **Begin Awakening**. Tap anywhere to skip.
- **System preview:** Status window (Rank E crest, Lv. 1, XP 0/100, STR/END/AGI/VIT bars), server status (**Server online (staging)** once staging is deployed), config source (**Game config cached (v1)** after the first online launch), **Replay intro**.
- Turn on airplane mode: the app still opens fine.

## Staging API (any browser)
- https://rank-zero-api-staging.assistant-service.workers.dev/health → `"status":"ok"`, `"env":"staging"`, `"features":{"ai":false}`
- …/v1/config → progression numbers + game wording
- …/openapi.json → API contract

## Backend (computer)
`cd backend && npm run dev` → open `http://localhost:8787/health`, `/v1/config`, `/openapi.json`.
