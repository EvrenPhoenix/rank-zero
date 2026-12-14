package app.rankzero.core.domain.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Game configuration parsed from the same JSON files the backend uses
 * (shared/game-config: ladders.json, rules.json, progression.json).
 * The app bundles them as assets; the server can send newer copies.
 */
@Serializable
enum class Track { @SerialName("push") PUSH, @SerialName("legs") LEGS, @SerialName("core") CORE, @SerialName("cardio") CARDIO;
    val key: String get() = name.lowercase()
    companion object {
        val ALL = entries.toList()

        /** The track the server calls [key] ("push"), or null for one a newer server added. */
        fun of(key: String): Track? = entries.firstOrNull { it.key == key.lowercase() }
    }
}

@Serializable
enum class Limitation {
    @SerialName("wrists") WRISTS, @SerialName("shoulders") SHOULDERS, @SerialName("lower_back") LOWER_BACK,
    @SerialName("knees") KNEES, @SerialName("ankles") ANKLES, @SerialName("neck") NECK,
}

@Serializable
enum class Unit { @SerialName("reps") REPS, @SerialName("seconds") SECONDS }

@Serializable
data class Dose(val sets: Int, val amount: Int)

@Serializable
data class StageDef(
    val id: String,
    val stage: Int,
    val unit: Unit,
    val perSide: Boolean = false,
    val start: Dose,
    val target: Dose,
    val step: Int,
    val restS: Int,
    val avoid: List<Limitation> = emptyList(),
) {
    fun isAllowed(limitations: Collection<Limitation>) = avoid.none { it in limitations }
}

@Serializable
data class Ladders(val version: Int, val tracks: Map<String, List<StageDef>>, val mobility: List<StageDef>)

@Serializable
data class Rules(
    val version: Int,
    val schedule: ScheduleRules,
    val progression: ProgressionRules,
    val missedDays: MissedDayRules,
    val xp: XpRules,
) {
    @Serializable data class ScheduleRules(val minTrainingDays: Int, val maxTrainingDays: Int, val maxRestDays: Int, val minRestDays: Int)
    @Serializable data class ProgressionRules(
        val hitsToAdvance: Int, val weeklyVolumeCapPercent: Int, val hardStreakToDeload: Int,
        val deloadPercent: Int, val lowCompletionPercent: Int, val stageWeightQuarters: Int,
    )
    @Serializable data class MissedDayRules(val missedBelowPercent: Int, val recoveryVolumePercent: Int, val slippingAfterMissed: Int, val resetDoseAfterMissed: Int)
    @Serializable data class XpRules(
        val exerciseBase: Int, val exercisePerStage: Int, val questBonusNormal: Int, val questBonusOther: Int,
        val streakBonusPercentPerDay: Int, val streakBonusMaxDays: Int,
    )
}

@Serializable
private data class ProgressionFile(val streak: Streak) {
    @Serializable data class Streak(val minQuestCompletion: Double)
}

class GameConfig(val ladders: Ladders, val rules: Rules, val streakMinPercent: Int) {
    fun stages(track: Track): List<StageDef> = ladders.tracks.getValue(track.key)
    fun stage(track: Track, stage: Int): StageDef = stageOrNull(track, stage) ?: throw IllegalArgumentException("no stage $stage on $track")
    /** [track]'s [stage], or null for one a newer server added past the end of this version's ladder. */
    fun stageOrNull(track: Track, stage: Int): StageDef? = stages(track).getOrNull(stage)
    fun mobility(id: String): StageDef = ladders.mobility.first { it.id == id }

    /** Highest allowed stage <= [stage]; stage 0 is always allowed. */
    fun highestAllowedStage(track: Track, stage: Int, limitations: Collection<Limitation>): Int {
        var s = minOf(stage, stages(track).size - 1)
        while (s > 0) {
            if (stage(track, s).isAllowed(limitations)) return s
            s--
        }
        return 0
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(laddersJson: String, rulesJson: String, progressionJson: String): GameConfig {
            val ladders = json.decodeFromString(Ladders.serializer(), laddersJson)
            require(Track.ALL.all { ladders.tracks.containsKey(it.key) }) { "ladders.json is missing a track" }
            val streak = json.decodeFromString(ProgressionFile.serializer(), progressionJson).streak
            return GameConfig(
                ladders = ladders,
                rules = json.decodeFromString(Rules.serializer(), rulesJson),
                streakMinPercent = Math.round(100 * streak.minQuestCompletion).toInt(),
            )
        }
    }
}
