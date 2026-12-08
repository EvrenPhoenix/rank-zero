package app.rankzero.core.domain.progression

import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Level curve. Mirrors backend/src/domain/leveling.ts 1:1; both are tested
 * against shared/test-vectors/level-curve.json.
 *
 * XP needed to go from level L to L+1 = round(base * L^exponent). Level starts at 1.
 */
data class LevelCurve(val base: Double, val exponent: Double, val maxLevel: Int) {
    init {
        require(base > 0 && exponent > 0) { "base and exponent must be positive" }
        require(maxLevel >= 2) { "maxLevel must be >= 2" }
    }

    companion object {
        /** Matches shared/game-config/progression.json (the server can override it via /v1/config). */
        val DEFAULT = LevelCurve(base = 100.0, exponent = 1.5, maxLevel = 100)
    }
}

data class LevelProgress(
    val level: Int,
    /** XP earned inside the current level. */
    val xpIntoLevel: Long,
    /** XP needed for the next level; 0 at max level. */
    val xpForNextLevel: Long,
) {
    /** 0.0–1.0 fill for the XP bar (1.0 at max level). */
    val fraction: Float
        get() = if (xpForNextLevel == 0L) 1f else (xpIntoLevel.toFloat() / xpForNextLevel).coerceIn(0f, 1f)
}

object Leveling {
    fun xpToNextLevel(level: Int, curve: LevelCurve): Long {
        require(level >= 1) { "invalid level $level" }
        if (level >= curve.maxLevel) return 0
        // JS Math.round and Kotlin roundToLong agree for positive values (never exactly .5 here).
        return (curve.base * level.toDouble().pow(curve.exponent)).roundToLong()
    }

    /** Total XP needed to reach [level] from zero (level 1 = 0 XP). */
    fun totalXpToReach(level: Int, curve: LevelCurve): Long {
        var sum = 0L
        for (l in 1 until minOf(level, curve.maxLevel)) sum += xpToNextLevel(l, curve)
        return sum
    }

    fun levelForTotalXp(totalXp: Long, curve: LevelCurve): LevelProgress {
        require(totalXp >= 0) { "invalid xp $totalXp" }
        var level = 1
        var floor = 0L
        while (level < curve.maxLevel) {
            val next = xpToNextLevel(level, curve)
            if (totalXp < floor + next) break
            floor += next
            level++
        }
        return LevelProgress(level, totalXp - floor, xpToNextLevel(level, curve))
    }
}
