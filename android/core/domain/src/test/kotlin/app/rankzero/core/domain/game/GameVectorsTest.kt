package app.rankzero.core.domain.game

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File

private val json = Json { ignoreUnknownKeys = true }
private val shared = File(System.getProperty("rankzero.sharedDir") ?: error("rankzero.sharedDir not set"))

internal fun loadConfig() = GameConfig.fromJson(
    File(shared, "game-config/ladders.json").readText(),
    File(shared, "game-config/rules.json").readText(),
    File(shared, "game-config/progression.json").readText(),
)

private fun <T> cases(file: String, field: String, serializer: KSerializer<T>): List<T> {
    val root = json.parseToJsonElement(File(shared, "test-vectors/game/$file").readText()) as kotlinx.serialization.json.JsonObject
    return json.decodeFromJsonElement(ListSerializer(serializer), root.getValue(field))
}

/** Every case was produced by the authoritative TypeScript engine; Kotlin must match exactly. */
class GameVectorsTest {
    private val engine = GameEngine(loadConfig())

    @Serializable private data class ScheduleCase(val trainingDays: List<Int>, val restDays: List<Int>, val week: List<DayType>)
    @Serializable private data class ProgressionCase(val state: TrackState, val result: SessionResult, val limitations: List<Limitation>, val expected: SessionOutcome)
    @Serializable private data class QuestCase(val input: GenerateInput, val expected: Quest)
    @Serializable private data class StreakCase(val ctx: PlayerContext, val history: List<DayRecord>, val today: String, val expected: Int)
    @Serializable private data class XpCase(val stage: Int, val completion: Int, val streak: Int, val expected: Int)
    @Serializable private data class BonusCase(val kind: QuestKind, val completion: Int, val streak: Int, val expected: Int)

    @Test
    fun schedule() {
        for (c in cases("schedule.json", "cases", ScheduleCase.serializer())) {
            assertThat(engine.restDays(c.trainingDays)).isEqualTo(c.restDays)
            val week = (0..6).map { engine.dayType(java.time.LocalDate.parse("2026-12-07").plusDays(it.toLong()).toString(), c.trainingDays) }
            assertThat(week).isEqualTo(c.week)
        }
    }

    @Test
    fun progression() {
        val all = cases("progression.json", "cases", ProgressionCase.serializer())
        assertThat(all).isNotEmpty()
        all.forEachIndexed { i, c ->
            assertWithMessage("case $i").that(engine.applySession(c.state, c.result, c.limitations)).isEqualTo(c.expected)
        }
    }

    @Test
    fun quests() {
        val all = cases("quests.json", "cases", QuestCase.serializer())
        assertThat(all.map { it.expected.kind }.toSet()).containsAtLeastElementsIn(QuestKind.entries)
        all.forEachIndexed { i, c -> assertWithMessage("case $i").that(engine.generateQuest(c.input)).isEqualTo(c.expected) }
    }

    @Test
    fun streak() {
        cases("streak.json", "cases", StreakCase.serializer()).forEachIndexed { i, c ->
            assertWithMessage("case $i").that(engine.currentStreak(c.ctx, c.history, c.today)).isEqualTo(c.expected)
        }
    }

    @Test
    fun xp() {
        for (c in cases("xp.json", "exercise", XpCase.serializer())) assertThat(engine.exerciseXp(c.stage, c.completion, c.streak)).isEqualTo(c.expected)
        for (c in cases("xp.json", "bonus", BonusCase.serializer())) assertThat(engine.questBonusXp(c.kind, c.completion, c.streak)).isEqualTo(c.expected)
    }

    @Test
    fun `beginner with a partial push-up starts at wall push-ups`() {
        val cfg = loadConfig()
        assertThat(cfg.stage(Track.PUSH, 0).id).isEqualTo("wall_pushup")
        assertThat(cfg.stage(Track.PUSH, 0).avoid).isEmpty()
    }
}
