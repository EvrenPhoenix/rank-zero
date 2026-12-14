// Records the app's baseline and startup profiles on a device or emulator (PLAN item 1):
// `./gradlew :app:generateE2eBaselineProfile` with one connected. CI does it on demand
// (.github/workflows/baseline-profile.yml), against the e2e build and a local Worker.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "app.rankzero.baselineprofile"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 28 // Macrobenchmark's own floor; the app's stays 26
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    targetProjectPath = ":app"
    // The app build the profile is recorded on (it signs in against a local Worker).
    buildTypes {
        create("e2e")
    }
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}

// Only the e2e build can sign in on an emulator (the test sign-in, plain HTTP to the local Worker):
// recording on any other build would stop at the sign-in screen.
androidComponents {
    beforeVariants { variant ->
        if (!variant.buildType.orEmpty().endsWith("E2e")) variant.enable = false
    }
}
