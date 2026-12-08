plugins {
    alias(libs.plugins.rankzero.android.library)
    alias(libs.plugins.rankzero.android.compose)
}

android {
    namespace = "app.rankzero.core.designsystem"
}

// Game wording comes from the single shared strings file.
val generateGameStrings = tasks.register<GenerateGameStringsTask>("generateGameStrings") {
    source.set(rootProject.layout.projectDirectory.file("../shared/game-config/game-strings.en.json"))
    outputDir.set(layout.buildDirectory.dir("generated/gameStrings/res"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(generateGameStrings, GenerateGameStringsTask::outputDir)
    }
}

dependencies {
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.ui.graphics)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
