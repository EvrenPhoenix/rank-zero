package app.rankzero.core.data

import app.rankzero.core.data.network.GameConfigDto
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.domain.progression.LevelCurve
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File

/**
 * The backend serves shared/game-config/{progression, game-strings} as
 * GET /v1/config. Build that exact payload from the shared files and make sure
 * our DTOs decode it — catches contract drift between Worker and app.
 */
class ContractTest {
    private val shared = File(System.getProperty("rankzero.sharedDir") ?: error("rankzero.sharedDir not set"))
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `config payload built from shared files decodes`() {
        val progression = File(shared, "game-config/progression.json").readText()
        val strings = File(shared, "game-config/game-strings.en.json").readText()
        val payload = """{"progression":$progression,"strings":$strings}"""

        val dto = json.decodeFromString(GameConfigDto.serializer(), payload)

        assertThat(dto.progression.levelCurve.toDomain()).isEqualTo(LevelCurve.DEFAULT)
        assertThat(dto.progression.ranks).containsExactly("F", "E", "D", "C", "B", "A", "S").inOrder()
        assertThat(dto.strings.terms["player"]).isEqualTo("Challenger")
        assertThat(dto.strings.systemLines).containsKey("intro_line_1")
        assertThat(dto.strings.exercises["wall_pushup_name"]).isEqualTo("Wall push-up")
        assertThat(dto.strings.titles).containsKey("first_step_name")
    }

    private val settings = """{"goals":[],"limitations":[],"trainingDays":[1,3,5],"timezone":"UTC","healthConsent":true%s}"""

    @Test
    fun `me decodes the System tuning opt-in and is off when an older server omits it`() {
        val now = """{"userId":"u","awakened":true,"aiAvailable":true,"today":"2026-12-11","settings":${settings.format(""","aiTuning":true,"aiPersonal":true""")}}"""
        val old = """{"userId":"u","awakened":true,"today":"2026-12-11","settings":${settings.format("")}}"""

        val a = json.decodeFromString(MeDto.serializer(), now)
        val b = json.decodeFromString(MeDto.serializer(), old)

        val aSettings = requireNotNull(a.settings)
        val bSettings = requireNotNull(b.settings)
        assertThat(a.aiAvailable).isTrue()
        assertThat(aSettings.aiTuning).isTrue()
        assertThat(aSettings.aiPersonal).isTrue()
        assertThat(bSettings.aiPersonal).isFalse()
        assertThat(b.aiAvailable).isFalse()
        assertThat(bSettings.aiTuning).isFalse()
    }
}
