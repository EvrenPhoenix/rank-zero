plugins {
    alias(libs.plugins.rankzero.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.serialization.json)
}

// Golden vectors shared with the backend live in <repo>/shared/test-vectors.
val sharedDir = rootProject.layout.projectDirectory.dir("../shared")
tasks.withType<Test>().configureEach {
    inputs.dir(sharedDir.dir("test-vectors")).withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("rankzero.sharedDir", sharedDir.asFile.absolutePath)
}
