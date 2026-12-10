package app.rankzero.core.data.network

import app.rankzero.core.domain.progression.LevelCurve
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Mirrors the Zod schemas in backend/src (contract: shared/openapi/openapi.json).

@Serializable
data class HealthDto(
    val status: String,
    val service: String,
    val env: String,
    val db: String,
    val time: String,
)

@Serializable
data class GameConfigDto(
    val progression: ProgressionConfigDto,
    val strings: GameStringsDto,
)

@Serializable
data class ProgressionConfigDto(
    val version: Int,
    val levelCurve: LevelCurveDto,
    val streak: StreakDto,
    val ranks: List<String>,
)

@Serializable
data class LevelCurveDto(val base: Double, val exponent: Double, val maxLevel: Int) {
    fun toDomain() = LevelCurve(base, exponent, maxLevel)
}

@Serializable
data class StreakDto(val minQuestCompletion: Double)

@Serializable
data class GameStringsDto(
    val version: Int,
    val terms: Map<String, String>,
    @SerialName("system_lines") val systemLines: Map<String, String>,
    val exercises: Map<String, String> = emptyMap(),
    val titles: Map<String, String> = emptyMap(),
)
