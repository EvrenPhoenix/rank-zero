package app.rankzero.core.data.network

import app.rankzero.core.domain.progression.LevelCurve
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Mirrors the Zod schemas in backend/src/routes (contract: shared/openapi/openapi.json).

@Serializable
data class HealthDto(val status: String, val service: String, val env: String, val db: String, val time: String)

// ------------------------------------------------------------------ config
@Serializable
data class GameConfigDto(val progression: ProgressionConfigDto, val strings: GameStringsDto)

@Serializable
data class ProgressionConfigDto(val version: Int, val levelCurve: LevelCurveDto, val streak: StreakDto, val ranks: List<String>)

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

// ------------------------------------------------------------------ passwordless auth (passkeys + 32-char recovery key)
@Serializable data class RefreshRequest(val refreshToken: String, val deviceName: String? = null)
@Serializable
data class UsernameAvailabilityDto(
    val username: String,
    val available: Boolean,
    val valid: Boolean,
    val code: String = "ok",
    val message: String,
)

@Serializable data class RegisterStartRequest(val username: String)
@Serializable data class LoginStartRequest(val username: String? = null)
@Serializable data class RecoverStartRequest(val username: String, val recoveryKey: String)
@Serializable
data class ChallengeOptionsDto(
    val challengeId: String,
    val expiresAt: Long,
    val options: JsonObject,
)

@Serializable
data class RecoveryChallengeDto(
    val challengeId: String,
    val expiresAt: Long,
    val username: String,
    val options: JsonObject,
)

@Serializable
data class PasskeyCredentialFinishRequest(
    val challengeId: String,
    val response: JsonObject,
    val label: String? = null,
    val deviceName: String? = null,
)

@Serializable
data class LoginFinishRequest(
    val challengeId: String,
    val response: JsonObject,
    val deviceName: String? = null,
)

@Serializable
data class PasskeyInfoDto(
    val id: String,
    val label: String,
    val deviceType: String,
    val backedUp: Boolean,
    val createdAt: Long,
    val lastUsedAt: Long? = null,
)

@Serializable
data class TokenPairDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Int,
    val sessionId: String = "",
    val isNewUser: Boolean = false,
)

@Serializable
data class AuthResultWithRecoveryDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Int,
    val sessionId: String = "",
    val isNewUser: Boolean = false,
    val username: String,
    val passkey: PasskeyInfoDto,
    val recoveryKey: String,
) {
    fun toTokenPair() = TokenPairDto(accessToken, refreshToken, expiresIn, sessionId, isNewUser)
}

@Serializable
data class ReauthFinishRequest(
    val challengeId: String,
    val scope: String,
    val response: JsonObject,
)

@Serializable
data class ReauthGrantDto(
    val reauthToken: String,
    val scope: String,
    val expiresAt: Long,
)

@Serializable data class ReauthTokenRequest(val reauthToken: String)
@Serializable data class ChangeUsernameRequest(val username: String, val reauthToken: String)
@Serializable data class ChangeUsernameResponse(val username: String)

@Serializable
data class ActiveSessionDto(
    val sessionId: String,
    val deviceName: String,
    val countryCode: String? = null,
    val createdAt: Long,
    val lastUsedAt: Long,
    val expiresAt: Long,
    val current: Boolean,
)

@Serializable data class RevokeOthersResponse(val revokedCount: Int)

@Serializable
data class RecoveryKeyStatusDto(
    val hasActiveKey: Boolean,
    val issuedAt: Long? = null,
    val confirmed: Boolean,
)

@Serializable data class ConfirmRecoveryKeyResponse(val confirmed: Boolean)
@Serializable data class RegenerateRecoveryKeyResponse(val recoveryKey: String, val issuedAt: Long)

// ------------------------------------------------------------------ me
@Serializable
data class ProfileDto(val username: String, val avatarId: String, val visibility: String, val equippedTitleId: String? = null)

@Serializable
data class SettingsDto(
    val goals: List<String>,
    val limitations: List<String>,
    val limitationsNote: String? = null,
    val trainingDays: List<Int>,
    val restDays: List<Int> = emptyList(),
    val reminderTime: String? = null,
    val timezone: String,
    val healthConsent: Boolean,
    val startDate: String? = null,
    /** Opted in to System tuning (AI); off by default (ADR-0013). */
    val aiTuning: Boolean = false,
    /** Opted in to Personalisation: System tuning also sees goals, limitations and the note. Needs [aiTuning]. */
    val aiPersonal: Boolean = false,
)

@Serializable
data class TrackProgressDto(
    val track: String,
    val stage: Int,
    val exerciseId: String,
    val amounts: List<Int>,
    val stageCount: Int,
    /** Sessions at this stage's target so far and hard ratings in a row: the engine needs them to move a track on offline. */
    val hits: Int = 0,
    val hardStreak: Int = 0,
)

@Serializable
data class StatsDto(val strength: Int, val endurance: Int, val agility: Int, val vitality: Int)

/**
 * A rank milestone: a best set at [minStage] of [track]. [stage] and [amount] say how this
 * Challenger meets it, or works toward it now (a later stage, or the last one their limitations
 * allow); older servers don't send them.
 */
@Serializable
data class RankBestDto(
    val track: String,
    val minStage: Int,
    val minAmount: Int,
    val met: Boolean,
    val stage: Int? = null,
    val amount: Int? = null,
)

@Serializable
data class NextRankDto(val rank: String, val minLevel: Int, val minBestStreak: Int, val bests: List<RankBestDto>)

@Serializable
data class StatusDto(
    val level: Int,
    val xp: Int,
    val xpIntoLevel: Int,
    val xpForNextLevel: Int,
    val rank: String,
    val stats: StatsDto,
    val streak: Int,
    val bestStreak: Int,
    val restDaysLeftThisWeek: Int,
    val dungeonsCleared: Int,
    val questsCompleted: Int,
    val tracks: List<TrackProgressDto>,
    val nextRank: NextRankDto? = null,
)

@Serializable
data class MeDto(
    val userId: String,
    val username: String? = null,
    val passkeyCount: Int = 0,
    val recoveryKeyConfirmed: Boolean = false,
    val recoveryKeyIssuedAt: Long? = null,
    val profile: ProfileDto? = null,
    val settings: SettingsDto? = null,
    val awakened: Boolean,
    /** AI tuning is live on this server: only then is the System tuning switch shown. */
    val aiAvailable: Boolean = false,
    val today: String,
    val status: StatusDto? = null,
)

@Serializable data class ProfileRequest(val username: String, val avatarId: String, val visibility: String = "friends", val birthYear: Int)

@Serializable
data class SettingsRequest(
    val goals: List<String>,
    val limitations: List<String>,
    val limitationsNote: String? = null,
    val trainingDays: List<Int>,
    val reminderTime: String? = null,
    val timezone: String,
    val healthConsent: Boolean = true,
)

@Serializable
data class AwakeningRequest(
    val pushups: Int,
    val pushupsPartial: Boolean,
    val squats: Int,
    val coreReps: Int,
    val cardioMinutes: Int,
    val cardioMode: String,
)

@Serializable
data class AwakeningResultDto(val tracks: List<TrackProgressDto>, val stats: StatsDto, val rank: String, val startDate: String)

@Serializable data class EquipTitleRequest(val titleId: String?)
@Serializable data class EquipTitleResponse(val equippedTitleId: String?)
@Serializable data class AiTuningRequest(val enabled: Boolean)
@Serializable data class AiTuningResponse(val aiTuning: Boolean, val aiPersonal: Boolean = false)
@Serializable data class AiPersonalResponse(val aiPersonal: Boolean)
@Serializable data class TimezoneRequest(val timezone: String)
@Serializable data class TimezoneResponse(val timezone: String, val today: String)
/** How far along a locked title that counts up is (quests, best streak, stages...); null otherwise. */
@Serializable data class TitleProgressDto(val current: Int, val target: Int)

@Serializable
data class TitleDto(
    val id: String,
    val category: String,
    val rarity: String,
    val unlocked: Boolean,
    val progress: TitleProgressDto? = null,
    val frame: String = id,
    val unlockedAt: Long? = null,
    val requirement: String = "",
    val howTo: String = "",
)
@Serializable data class TitlesDto(val titles: List<TitleDto>)

// ------------------------------------------------------------------ quests
@Serializable
data class QuestExerciseDto(
    val position: Int,
    val track: String,
    val exerciseId: String,
    val stage: Int,
    val unit: String,
    val perSide: Boolean,
    val amounts: List<Int>,
    val restS: Int,
    val done: List<Int?>,
    val rating: String? = null,
    val finalized: Boolean,
    /** Eased by the AI (ADR-0013): shown as tuned and never moves the stage. */
    val adapted: Boolean = false,
)

@Serializable
data class QuestDto(
    val id: String,
    val date: String,
    val kind: String,
    val dayType: String,
    val messageKey: String,
    val completion: Int,
    val completedAt: Long? = null,
    /** The daily check-in for this date is saved (set at once offline, confirmed by the server). */
    val checkedIn: Boolean = false,
    /** The saved answers, so "Update" starts from them. */
    val checkin: QuestCheckinDto? = null,
    val exercises: List<QuestExerciseDto>,
    /** rules | rules_local | ai. "ai" = the System tuned today's quest (ADR-0013). */
    val source: String = "rules",
)

@Serializable
data class QuestCheckinDto(
    val energy: Int? = null,
    val soreness: Int? = null,
    val sleep: Int? = null,
    val pain: Boolean = false,
    val painArea: String? = null,
)

@Serializable data class QuestsDto(val today: String, val quests: List<QuestDto>)

/** One offline action. `type` is set_done | exercise_rated | checkin; unused fields are omitted. */
@Serializable
data class SyncOpDto(
    val opId: String,
    val type: String,
    val date: String,
    /** The server's quest the set or rating was made on, so the server keeps that quest as it is. */
    val questId: String? = null,
    val position: Int? = null,
    val setIndex: Int? = null,
    val amount: Int? = null,
    val rating: String? = null,
    val at: Long? = null,
    val energy: Int? = null,
    val soreness: Int? = null,
    val sleep: Int? = null,
    val pain: Boolean? = null,
    val painArea: String? = null,
)

@Serializable data class SyncRequest(val ops: List<SyncOpDto>)
@Serializable data class SkippedOpDto(val opId: String, val reason: String)

@Serializable
data class SyncResponseDto(
    val applied: List<String>,
    val skipped: List<SkippedOpDto>,
    val events: List<JsonObject>,
    val quests: List<QuestDto>,
    val status: StatusDto? = null,
)

// Parties and the weekly Rift (ADR-0014). Server-owned: the app shows what it last fetched.
@Serializable data class PartyMemberDto(
    val userId: String,
    val username: String,
    val avatarId: String,
    val role: String,
    val rank: String,
    val level: Int,
    val streak: Int,
    val titleId: String? = null,
    /** "done", "open" or "rest": this member's quest for their own local today. */
    val today: String,
)
@Serializable data class RiftHitDto(val userId: String, val damage: Int)
@Serializable data class RiftDto(val weekStart: String, val hp: Int, val damage: Int, val clearedAt: String? = null, val hits: List<RiftHitDto> = emptyList())
@Serializable data class PartyDto(
    val id: String,
    val inviteCode: String? = null,
    val inviteExpiresAt: String? = null,
    val maxMembers: Int = 5,
    val members: List<PartyMemberDto>,
    val rift: RiftDto,
    /** Made by matchmaking (strangers): the chat is signals only. */
    val matched: Boolean = false,
)
@Serializable data class PartyResponse(
    val party: PartyDto? = null,
    /** Set while you wait for a match. */
    val matchingSince: String? = null,
)
@Serializable data class MatchResultDto(val status: String, val party: PartyDto? = null, val waitingSince: String? = null)
@Serializable data class JoinPartyRequest(val code: String)

// party chat (ADR-0014)
@Serializable
data class ChatMessageDto(
    val id: String,
    val userId: String,
    /** "text" or "signal"; for a signal, [body] is its id ("lets_go"). */
    val kind: String,
    val body: String,
    /** Epoch ms, server time. */
    val createdAt: Long,
)

@Serializable
data class ChatPageDto(
    /** "text" only when every member is 18+; otherwise "signals". */
    val mode: String = "signals",
    val signals: List<String> = emptyList(),
    /** Newest first. */
    val messages: List<ChatMessageDto> = emptyList(),
    val nextBefore: Long? = null,
)

@Serializable data class SendChatRequest(val clientId: String, val text: String? = null, val signal: String? = null)
@Serializable data class SendChatResponse(val message: ChatMessageDto)
@Serializable data class ReportRequest(val reason: String? = null)
