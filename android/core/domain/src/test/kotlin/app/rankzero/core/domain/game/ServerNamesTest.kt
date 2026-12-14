package app.rankzero.core.domain.game

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The phone reads track and quest kind names and stage numbers the server sends. A newer server
 * may add one this app version doesn't know: it reads as null (and is left out), never as a crash.
 */
class ServerNamesTest {
    @Test
    fun `every track and kind reads back from the name the server uses`() {
        Track.entries.forEach { assertThat(Track.of(it.key)).isEqualTo(it) }
        QuestKind.entries.forEach { assertThat(QuestKind.of(it.name.lowercase())).isEqualTo(it) }
        assertThat(Track.of("PUSH")).isEqualTo(Track.PUSH)
    }

    @Test
    fun `a name a newer server added reads as unknown`() {
        assertThat(Track.of("balance")).isNull()
        assertThat(Track.of("")).isNull()
        assertThat(QuestKind.of("challenge")).isNull()
    }

    @Test
    fun `a stage past the end of this version's ladder reads as unknown`() {
        val config = loadConfig()
        Track.entries.forEach { track ->
            val last = config.stages(track).size - 1
            assertThat(config.stageOrNull(track, last)).isEqualTo(config.stage(track, last))
            assertThat(config.stageOrNull(track, last + 1)).isNull()
        }
    }
}
