package app.rankzero.core.domain.progression

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

private val lenientJson = Json { ignoreUnknownKeys = true }

/** Runs the same golden vectors as the backend (shared/test-vectors/level-curve.json). */
class LevelingTest {
    @Serializable
    private data class Curve(val base: Double, val exponent: Double, val maxLevel: Int)

    @Serializable
    private data class LevelStep(val level: Int, val xpToNextLevel: Long, val totalXpToReach: Long)

    @Serializable
    private data class Case(val totalXp: Long, val level: Int, val xpIntoLevel: Long, val xpForNextLevel: Long)

    @Serializable
    private data class Vectors(val curve: Curve, val levels: List<LevelStep>, val cases: List<Case>)

    private val vectors: Vectors by lazy {
        val shared = System.getProperty("rankzero.sharedDir") ?: error("rankzero.sharedDir not set")
        val text = File(shared, "test-vectors/level-curve.json").readText()
        lenientJson.decodeFromString(Vectors.serializer(), text)
    }

    private val curve get() = vectors.curve.let { LevelCurve(it.base, it.exponent, it.maxLevel) }

    @Test
    fun `default curve matches the shared vectors`() {
        assertThat(LevelCurve.DEFAULT).isEqualTo(curve)
    }

    @Test
    fun `xp per level matches golden vectors`() {
        for (step in vectors.levels) {
            assertThat(Leveling.xpToNextLevel(step.level, curve)).isEqualTo(step.xpToNextLevel)
            assertThat(Leveling.totalXpToReach(step.level, curve)).isEqualTo(step.totalXpToReach)
        }
    }

    @Test
    fun `level for total xp matches golden vectors`() {
        for (c in vectors.cases) {
            assertThat(Leveling.levelForTotalXp(c.totalXp, curve))
                .isEqualTo(LevelProgress(c.level, c.xpIntoLevel, c.xpForNextLevel))
        }
    }

    @Test
    fun `fraction is clamped and full at max level`() {
        assertThat(LevelProgress(1, 50, 100).fraction).isEqualTo(0.5f)
        assertThat(LevelProgress(100, 10, 0).fraction).isEqualTo(1f)
    }

    @Test
    fun `invalid input is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { Leveling.levelForTotalXp(-1, curve) }
        assertThrows(IllegalArgumentException::class.java) { Leveling.xpToNextLevel(0, curve) }
    }
}
