# 0012 · Android sign-in, sessions and offline-first sync
**Status:** accepted (Phase 1)

**Sign-in.** Android Credential Manager "Sign in with Google" (`GetSignInWithGoogleOption` with our **Web** client ID as `serverClientId`) → Google ID token → `POST /v1/auth/google`. Google also requires an **Android** OAuth client for the package + signing SHA-1. To keep that SHA-1 stable, CI signs **debug** builds with the upload key too (`D6:C5:…:9D:88`); a developer building locally adds their own debug SHA-1 as another Android client. Debug builds also offer the dev/staging magic-link test sign-in (token pasted from the server log).

**Sessions.** Access token in memory only; refresh token encrypted at rest (AES-GCM key in the Android Keystore, DataStore). An OkHttp interceptor adds the token; an authenticator refreshes once on 401 (serialized, since refresh tokens are single-use). Logs never include headers or bodies.

**Offline-first.** Room caches quests, the `/v1/me` snapshot, an **outbox** of actions and pending celebrations. Every action updates the local quest immediately and is queued with a UUID op id; `SyncWorker` (WorkManager, network-constrained, backoff) replays the outbox in order; the server is idempotent by op id. After a sync, still-pending ops are re-applied on top of the server's quests, so nothing done offline is lost. If there's no cached quest for today, the phone builds one with the Kotlin engine from the cached state (same safety rules). Game config ships as assets copied from `shared/game-config`.

**Reminders.** Local only in Phase 1: a one-shot WorkManager job at the reminder time (notifies only if today's quest isn't done) plus a midnight job that pre-builds the day's quest. Push (FCM) comes with parties in Phase 2.
