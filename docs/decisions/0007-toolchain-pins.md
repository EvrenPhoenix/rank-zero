# 0007 · Toolchain pins and workarounds
**Status:** accepted (Phase 0); revisit each phase

- **Kotlin 2.4.21** (not 2.5.0): Hilt 2.61 can't read Kotlin 2.5 metadata yet.
- **compileSdk 37.1**: required by Compose BOM 2026.12; targetSdk 37, minSdk 26.
- **AGP 9.5.3 + Gradle 9.9.3** with the configuration cache on (it failed with Kotlin 2.5.0; works with 2.4.21).
- **Robolectric** UI tests run with `sdk=35` (`robolectric.properties`).
- **Backend:** `@cloudflare/vitest-plugin` (successor of the deprecated `vitest-pool-workers`), Vitest 4.1, TypeScript 5.9 (typescript-eslint doesn't support TS 7 yet), Hono 4.x. `.npmrc` sets `legacy-peer-deps=true` to avoid an npm 10 crash resolving Vitest's optional peers.
