plugins {
    alias(libs.plugins.rankzero.android.library)
    alias(libs.plugins.rankzero.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room)
}

android {
    namespace = "app.rankzero.core.data"
}

// Bundle the shared game config (ladders, rules, avatars...) so the engine works offline.
val copyGameConfig = tasks.register<CopyGameConfigTask>("copyGameConfig") {
    source.set(rootProject.layout.projectDirectory.dir("../shared/game-config"))
    outputDir.set(layout.buildDirectory.dir("generated/gameConfig/assets"))
}
androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyGameConfig, CopyGameConfigTask::outputDir)
    }
}

room {
    // Exported schemas are committed so migrations can be verified.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    api(project(":core:domain"))
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    api(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}

val sharedDir = rootProject.layout.projectDirectory.dir("../shared")
tasks.withType<Test>().configureEach {
    inputs.dir(sharedDir.dir("game-config")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("rankzero.sharedDir", sharedDir.asFile.absolutePath)
}
