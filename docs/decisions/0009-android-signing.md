# 0009 · Upload key + Play App Signing
**Status:** accepted (Phase 0)

**Decision.** We generate an **upload key** (RSA 4096, PKCS12, ~27-year validity). CI signs release AABs with it from GitHub Actions secrets. Google Play App Signing keeps the app-signing key, so a lost upload key can be reset. The owner keeps an offline backup of the keystore and its password in a password manager. The keystore is never committed or pasted into chat.
