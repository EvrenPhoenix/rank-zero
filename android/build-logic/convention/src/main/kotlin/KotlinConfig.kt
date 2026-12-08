import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

/** Kotlin compiles to the same JVM target as Java in every module. */
internal fun Project.configureKotlinJvmTarget() {
    tasks.withType(KotlinCompilationTask::class.java).configureEach {
        (compilerOptions as? KotlinJvmCompilerOptions)?.apply {
            jvmTarget.set(JvmTarget.fromTarget(ProjectConfig.JVM_TARGET))
            allWarningsAsErrors.set(false)
        }
    }
}
