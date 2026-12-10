import groovy.json.JsonSlurper
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Turns shared/game-config/game-strings.en.json (the ONE file holding all game
 * wording) into Android string resources:
 *   terms.player              -> R.string.term_player
 *   system_lines.intro_line_1 -> R.string.system_intro_line_1
 *   exercises.wall_pushup_name -> R.string.ex_wall_pushup_name
 *   titles.first_step_name    -> R.string.title_first_step_name
 */
@CacheableTask
abstract class GenerateGameStringsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val root = JsonSlurper().parse(source.get().asFile) as Map<String, Any?>
        val sections = listOf("terms" to "term_", "system_lines" to "system_", "exercises" to "ex_", "titles" to "title_")
        val xml = buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("<!-- GENERATED from shared/game-config/game-strings.en.json. Do not edit. -->")
            appendLine("<resources>")
            for ((section, prefix) in sections) {
                @Suppress("UNCHECKED_CAST")
                val entries = root[section] as? Map<String, Any?> ?: error("missing '$section' in ${source.get().asFile}")
                for ((key, value) in entries.toSortedMap()) {
                    require(key.matches(Regex("[a-z0-9_]+"))) { "invalid key '$key' (use snake_case)" }
                    appendLine("""    <string name="$prefix$key">${escape(value.toString())}</string>""")
                }
            }
            appendLine("</resources>")
        }
        val dir = outputDir.get().asFile.resolve("values")
        dir.mkdirs()
        dir.resolve("game_strings.xml").writeText(xml)
    }

    private fun escape(s: String): String = s
        .replace("\\", "\\\\")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("'", "\\'")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("@", "\\@")
        .replace("?", "\\?")
}
