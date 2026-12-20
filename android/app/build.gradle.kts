import java.util.Properties

plugins {
    alias(libs.plugins.rankzero.android.application)
    alias(libs.plugins.rankzero.android.compose)
    alias(libs.plugins.rankzero.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.baselineprofile)
}

/** Read a setting from env (CI) first, then gradle property / local.properties. */
fun setting(env: String, prop: String): String? {
    System.getenv(env)?.takeIf { it.isNotBlank() }?.let { return it }
    (findProperty(prop) as String?)?.takeIf { it.isNotBlank() }?.let { return it }
    val local = rootProject.file("local.properties")
    if (local.exists()) {
        val p = Properties().apply { local.inputStream().use { load(it) } }
        p.getProperty(prop)?.takeIf { it.isNotBlank() }?.let { return it }
    }
    return null
}

// Default = local `wrangler dev` seen from the Android emulator.
val apiBaseUrl = setting("RZ_API_BASE_URL", "rankzero.apiBaseUrl") ?: "http://10.0.2.2:8787/"
// Google Sign-In Web client ID (public, not a secret): project rank-zero-517304.
val googleWebClientId = setting("RZ_GOOGLE_WEB_CLIENT_ID", "rankzero.googleWebClientId")
    ?: "580909247682-214gqddllth5o1qhb86kt6fjnk6780jk.apps.googleusercontent.com"

android {
    namespace = "app.rankzero.android"

    defaultConfig {
        applicationId = "app.rankzero.android"
        versionCode = (setting("RZ_VERSION_CODE", "rankzero.versionCode") ?: "1").toInt()
        versionName = "0.1.0"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
        // The test sign-in (magic link, token handed back by a local `wrangler dev`): debug and e2e only.
        buildConfigField("boolean", "DEV_SIGN_IN", "false")
    }

    // Release signing: keystore + passwords come ONLY from env/CI secrets.
    val keystorePath = setting("RZ_UPLOAD_KEYSTORE", "rankzero.uploadKeystore")
    signingConfigs {
        if (keystorePath != null) {
            create("upload") {
                storeFile = file(keystorePath)
                val storePw = setting("RZ_UPLOAD_KEYSTORE_PASSWORD", "rankzero.uploadKeystorePassword")
                storePassword = storePw
                // The alias isn't secret; PKCS12 uses one password for store and key.
                keyAlias = setting("RZ_UPLOAD_KEY_ALIAS", "rankzero.uploadKeyAlias") ?: "rankzero-upload"
                keyPassword = setting("RZ_UPLOAD_KEY_PASSWORD", "rankzero.uploadKeyPassword") ?: storePw
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // CI signs debug builds with the upload key too, so Google Sign-In's
            // registered SHA-1 stays the same on every build (ADR-0012).
            signingConfigs.findByName("upload")?.let { signingConfig = it }
            buildConfigField("boolean", "DEV_SIGN_IN", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("upload")?.let { signingConfig = it }
        }
        // The phone test build (owner decision 2026-12-11): optimised like release (R8, not
        // debuggable) so responsiveness is judged fairly, but the same package and signing
        // key as the debug test APK, so Google Sign-In's registered client keeps working.
        create("staging") {
            initWith(getByName("release"))
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-staging"
            matchingFallbacks += listOf("release")
        }
        // CI's emulator only, never handed to anyone: the staging build (R8, not debuggable) talking to
        // a local `wrangler dev` on the emulator's host, with the test sign-in, so a script can sign in
        // and open every tab (scripts/android-e2e.sh). Plain HTTP only to that host (src/e2e).
        create("e2e") {
            initWith(getByName("staging"))
            versionNameSuffix = "-e2e"
            matchingFallbacks += listOf("staging", "release")
            // The phone's own port 8787, which `adb reverse` carries to the computer's Worker: no
            // network between them needed (an emulator's can fail to come up).
            buildConfigField("String", "API_BASE_URL", "\"http://127.0.0.1:8787/\"")
            buildConfigField("boolean", "DEV_SIGN_IN", "true")
        }
    }

    buildFeatures {
        buildConfig = true
    }
    // The app is English only, so libraries' strings in ~80 other languages were dead weight
    // (most of resources.arsc). docs/android-optimisation/PLAN.md, "Decisions".
    androidResources {
        localeFilters += "en"
        // Setting asset patterns replaces AGP's default list, so it is repeated here first. The
        // last one leaves out OkHttp's public suffix list (130 KB, ~40 KB in the APK): OkHttp
        // reads it only for cookies and HttpUrl.topPrivateDomain(), which the app never uses
        // (core/data HttpClientTest checks the clients keep no cookies). PLAN.md item 6.
        ignoreAssetsPatterns += listOf(
            "!.svn", "!.git", "!.ds_store", "!*.scc", ".*", "<dir>_*", "!CVS", "!thumbs.db", "!picasa.ini", "!*~",
            "!PublicSuffixDatabase.list",
        )
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// Screenshot tests compare against the shots stored in src/test/screenshots;
// -Pscreenshots.record=true rewrites them instead (see ScreenshotTest).
tasks.withType<Test>().configureEach {
    val record = providers.gradleProperty("screenshots.record").orElse("false")
    inputs.files(fileTree("src/test/screenshots")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.property("screenshotsRecord", record)
    systemProperty("rankzero.screenshots.record", record.get())
    // FullPageShots draws every screen 2400dp tall for review; only with -Pscreenshots.full=true.
    if (providers.gradleProperty("screenshots.full").orNull != "true") filter.excludeTestsMatching("*FullPageShots")
    // LargeTextShots draws them again at 200% text size for review; only with -Pscreenshots.large=true.
    if (providers.gradleProperty("screenshots.large").orNull != "true") filter.excludeTestsMatching("*LargeTextShots")
}

// The baseline profile recorded on a device by :baselineprofile (PLAN item 1), only on
// demand (never in a normal build), from the e2e build. They land in src/main/generated, so every
// build type ships them; R8 rewrites them to the final names.
baselineProfile {
    automaticGenerationDuringBuild = false
    mergeIntoMain = true
    variants {
        create("e2e") { from(project(":baselineprofile")) }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:domain"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    // Temporarily removed while username + dual-password testing auth replaces Google Sign-In.
    // Re-add androidx.credentials, androidx.credentials.play.services and googleid to reinstate Google auth.
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.runtime) // WriteTransactionTest opens an in-memory database
    testImplementation(libs.okhttp) // SignInViewModelTest implements RankZeroApi directly
    testImplementation(libs.retrofit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
