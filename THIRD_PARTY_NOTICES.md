# Third-Party Notices

Rank Zero is proprietary software (see [LICENSE](LICENSE)). The third-party open-source components listed below remain licensed exclusively under their own upstream terms, which are not superseded or restricted by Rank Zero's proprietary licence.

Full upstream licence texts ship inside each dependency's published artifact or package metadata.

---

## Android App (`android/`)

Versions are pinned in [`android/gradle/libs.versions.toml`](android/gradle/libs.versions.toml).

### Runtime & Core Libraries

| Component | Licence | Upstream |
|---|---|---|
| Kotlin Standard Library & Compiler Runtime | Apache-2.0 | [JetBrains/kotlin](https://github.com/JetBrains/kotlin) |
| `kotlinx.coroutines` | Apache-2.0 | [Kotlin/kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) |
| `kotlinx.serialization` | Apache-2.0 | [Kotlin/kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) |
| AndroidX Jetpack (`core-ktx`, `core-splashscreen`, `activity-compose`, `navigation-compose`, `lifecycle`, `compose-bom` / UI / Foundation / Material 3, `room`, `work`, `datastore`, `credentials`, `biometric`, `hilt`, `benchmark-macro-junit4`) | Apache-2.0 | [androidx/androidx](https://github.com/androidx/androidx) |
| ZXing Core (`com.google.zxing:core`) | Apache-2.0 | [zxing/zxing](https://github.com/zxing/zxing) |
| Dagger Hilt | Apache-2.0 | [google/dagger](https://github.com/google/dagger) |
| Retrofit | Apache-2.0 | [square/retrofit](https://github.com/square/retrofit) |
| OkHttp | Apache-2.0 | [square/okhttp](https://github.com/square/okhttp) |
| Coil 3 (`coil-compose`) | Apache-2.0 | [coil-kt/coil](https://github.com/coil-kt/coil) |

### Test & Build Tooling

| Component | Licence | Upstream |
|---|---|---|
| JUnit 4 | EPL-1.0 | [junit-team/junit4](https://github.com/junit-team/junit4) |
| Google Truth | Apache-2.0 | [google/truth](https://github.com/google/truth) |
| Turbine | Apache-2.0 | [cashapp/turbine](https://github.com/cashapp/turbine) |
| Robolectric | MIT | [robolectric/robolectric](https://github.com/robolectric/robolectric) |
| AndroidX Test (`ext:junit`, `uiautomator`) | Apache-2.0 | [android/android-test](https://github.com/android/android-test) |
| Android Gradle Plugin (`com.android.tools.build:gradle`) | Apache-2.0 | [Android Open Source Project](https://developer.android.com/build) |
| KSP (Kotlin Symbol Processing) | Apache-2.0 | [google/ksp](https://github.com/google/ksp) |

---

## Cloudflare Worker Backend (`backend/`)

Versions are pinned in [`backend/package.json`](backend/package.json) and `backend/package-lock.json`.

### Runtime Dependencies

| Package | Licence | Upstream |
|---|---|---|
| `hono` | MIT | [honojs/hono](https://github.com/honojs/hono) |
| `@hono/zod-openapi` | MIT | [honojs/middleware](https://github.com/honojs/middleware) |
| `@simplewebauthn/server` | MIT | [MasterKale/SimpleWebAuthn](https://github.com/MasterKale/SimpleWebAuthn) |
| `jose` | MIT | [panva/jose](https://github.com/panva/jose) |
| `zod` | MIT | [colinhacks/zod](https://github.com/colinhacks/zod) |

### Development & Build Tooling

| Package | Licence | Upstream |
|---|---|---|
| `wrangler` | MIT OR Apache-2.0 | [cloudflare/workers-sdk](https://github.com/cloudflare/workers-sdk) |
| `@cloudflare/workers-types` | MIT OR Apache-2.0 | [cloudflare/workerd](https://github.com/cloudflare/workerd) |
| `@cloudflare/vitest-plugin` | MIT | [cloudflare/workers-sdk](https://github.com/cloudflare/workers-sdk) |
| `vitest` | MIT | [vitest-dev/vitest](https://github.com/vitest-dev/vitest) |
| `typescript` | Apache-2.0 | [microsoft/TypeScript](https://github.com/microsoft/TypeScript) |
| `eslint`, `@eslint/js` | MIT | [eslint/eslint](https://github.com/eslint/eslint) |
| `typescript-eslint` | MIT | [typescript-eslint/typescript-eslint](https://github.com/typescript-eslint/typescript-eslint) |
| `prettier` | MIT | [prettier/prettier](https://github.com/prettier/prettier) |
| `tsx` | MIT | [privatenumber/tsx](https://github.com/privatenumber/tsx) |
| `@types/node` | MIT | [DefinitelyTyped/DefinitelyTyped](https://github.com/DefinitelyTyped/DefinitelyTyped) |

---

## Notes on Transitive Dependencies

Transitive dependencies pulled in by Gradle and npm retain their own licences. To inspect the full dependency tree locally:

- Backend: `cd backend && npm ls --all`
- Android: `cd android && ./gradlew :app:dependencies --configuration releaseRuntimeClasspath`
