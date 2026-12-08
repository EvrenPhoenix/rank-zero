plugins {
    alias(libs.plugins.rankzero.android.library)
    alias(libs.plugins.rankzero.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room)
}

android {
    namespace = "app.rankzero.core.data"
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
