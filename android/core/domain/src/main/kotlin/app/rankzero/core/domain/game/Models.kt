package app.rankzero.core.domain.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Rating { @SerialName("easy") EASY, @SerialName("okay") OKAY, @SerialName("hard") HARD }

@Serializable
enum class QuestKind {
    @SerialName("normal") NORMAL, @SerialName("light") LIGHT, @SerialName("rest") REST,
    @SerialName("recovery") RECOVERY, @SerialName("slipping") SLIPPING, @SerialName("mobility") MOBILITY;

    companion object {
        /** The kind the server calls [name] ("normal"), or null for one a newer server added. */
        fun of(name: String): QuestKind? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

@Serializable
enum class DayType { @SerialName("training") TRAINING, @SerialName("light") LIGHT, @SerialName("rest") REST }

/** Where a Challenger stands on one track; [amounts] is the next prescription (one entry per set). */
@Serializable
data class TrackState(val track: Track, val stage: Int, val amounts: List<Int>, val hits: Int, val hardStreak: Int)

/** One past day as the engine needs it. [volume] = weighted volume per track key ("push", ...). */
@Serializable
data class DayRecord(val date: String, val kind: QuestKind, val completion: Int, val volume: Map<String, Int> = emptyMap())

@Serializable
data class QuestExercise(
    /** "push" | "legs" | "core" | "cardio" | "mobility" */
    val track: String,
    val exerciseId: String,
    val stage: Int,
    val unit: Unit,
    val perSide: Boolean,
    val amounts: List<Int>,
    val restS: Int,
)

@Serializable
data class Quest(val date: String, val kind: QuestKind, val dayType: DayType, val messageKey: String, val exercises: List<QuestExercise>)

@Serializable
data class PlayerContext(val trainingDays: List<Int>, val limitations: List<Limitation>, val startDate: String)

@Serializable
data class GenerateInput(
    val date: String,
    val startDate: String,
    val trainingDays: List<Int>,
    val limitations: List<Limitation>,
    val tracks: List<TrackState>,
    val history: List<DayRecord>,
    val painToday: Boolean,
    val painDaysLast7: Int,
    /** Player's current local date; days on/after it are in progress, never "missed". */
    val asOf: String? = null,
) {
    val context get() = PlayerContext(trainingDays, limitations, startDate)
}

@Serializable
data class SessionResult(
    val kind: QuestKind,
    val exerciseStage: Int,
    val prescribed: List<Int>,
    val done: List<Int>,
    val rating: Rating,
    /** Prescription eased by the AI (ADR-0013): never changes progression. */
    val adapted: Boolean = false,
)

@Serializable
data class SessionOutcome(val state: TrackState, val stageUp: Boolean)
