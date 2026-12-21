package app.rankzero.core.data.repository

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.accountOf
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.ActiveSessionDto
import app.rankzero.core.data.network.AiTuningRequest
import app.rankzero.core.data.network.AwakeningRequest
import app.rankzero.core.data.network.AwakeningResultDto
import app.rankzero.core.data.network.ChangeUsernameRequest
import app.rankzero.core.data.network.EquipTitleRequest
import app.rankzero.core.data.network.LoginFinishRequest
import app.rankzero.core.data.network.LoginStartRequest
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.PasskeyCredentialFinishRequest
import app.rankzero.core.data.network.PasskeyInfoDto
import app.rankzero.core.data.network.ProfileRequest
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.ReauthFinishRequest
import app.rankzero.core.data.network.ReauthTokenRequest
import app.rankzero.core.data.network.RecoverStartRequest
import app.rankzero.core.data.network.RecoveryKeyStatusDto
import app.rankzero.core.data.network.RefreshRequest
import app.rankzero.core.data.network.RegisterStartRequest
import app.rankzero.core.data.network.SettingsRequest
import app.rankzero.core.data.network.TimezoneRequest
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.network.TokenPairDto
import app.rankzero.core.data.network.UsernameAvailabilityDto
import app.rankzero.core.data.system.AppLockPreferences
import app.rankzero.core.data.system.NoOpAppLockPreferences
import app.rankzero.core.data.system.NoOpTitleSeenPreferences
import app.rankzero.core.data.system.TitleSeenPreferences
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException

private val errorJson = Json { ignoreUnknownKeys = true }

/** A readable message from an API error body ({ error: { message } }). */
fun Throwable.userMessage(): String {
    if (this is HttpException) {
        val body = response()?.errorBody()?.string().orEmpty()
        runCatching {
            errorJson.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        return "We couldn't complete that right now (error ${code()}). Please try again."
    }
    return "No connection. Please check your internet and try again."
}

/** True when the server returned HTTP 409 Conflict. */
fun Throwable.isConflict(): Boolean = this is HttpException && code() == 409

@Singleton
class PlayerRepository @Inject constructor(
    private val api: RankZeroApi,
    private val dao: GameDao,
    private val json: Json,
    private val session: SessionManager,
    private val quests: QuestRepository,
    private val clock: Clock,
    private val shared: SharedFiles,
    private val appLock: AppLockPreferences = NoOpAppLockPreferences,
    private val titleSeen: TitleSeenPreferences = NoOpTitleSeenPreferences,
) {
    val me: Flow<MeDto?> = dao.observeSnapshot().map { s -> s?.let(::decodeMe) }
    val pendingRecoveryKey: StateFlow<String?> = session.pendingRecoveryKey
    val pendingRecoveryIsOnboarding: StateFlow<Boolean> = session.pendingRecoveryIsOnboarding

    suspend fun cachedMe(): MeDto? = dao.snapshot()?.let(::decodeMe)

    private fun decodeMe(s: SnapshotEntity): MeDto? =
        runCatching { json.decodeFromString(MeDto.serializer(), s.meJson) }.getOrNull()

    suspend fun refreshMe(): Result<MeDto> = runCatchingIo {
        api.me().also {
            dao.upsertSnapshot(SnapshotEntity(meJson = json.encodeToString(MeDto.serializer(), it), updatedAtMillis = clock.nowMillis()))
        }
    }

    // ------------------------------------------------------------------ passwordless auth

    suspend fun checkUsernameAvailable(username: String): Result<UsernameAvailabilityDto> =
        runCatchingIo { api.checkUsernameAvailable(username) }

    suspend fun registerStart(username: String) =
        runCatchingIo { api.registerStart(RegisterStartRequest(username)) }

    suspend fun registerFinish(challengeId: String, response: JsonObject, label: String? = null): Result<MeDto> =
        runCatchingIo {
            val out = api.registerFinish(PasskeyCredentialFinishRequest(challengeId, response, label))
            session.presentRecoveryKey(out.recoveryKey, isOnboarding = true)
            signedIn(out.toTokenPair()).getOrThrow()
        }

    suspend fun loginStart(username: String? = null) =
        runCatchingIo { api.loginStart(LoginStartRequest(username)) }

    suspend fun loginFinish(challengeId: String, response: JsonObject): Result<MeDto> =
        runCatchingIo {
            val tokens = api.loginFinish(LoginFinishRequest(challengeId, response))
            signedIn(tokens).getOrThrow()
        }

    suspend fun recoverStart(username: String, recoveryKey: String) =
        runCatchingIo { api.recoverStart(RecoverStartRequest(username.trim(), recoveryKey)) }

    suspend fun recoverFinish(challengeId: String, response: JsonObject, label: String? = null): Result<MeDto> =
        runCatchingIo {
            val out = api.recoverFinish(PasskeyCredentialFinishRequest(challengeId, response, label))
            session.presentRecoveryKey(out.recoveryKey, isOnboarding = false)
            signedIn(out.toTokenPair()).getOrThrow()
        }

    suspend fun confirmAndDismissRecoveryKey(): Result<Unit> {
        val result = runCatchingIo { api.confirmRecoveryKey() }.map {}
        session.clearPendingRecoveryKey()
        runCatchingIo { refreshMe() }
        return result
    }

    fun presentRecoveryKey(formattedKey: String, isOnboarding: Boolean = false) {
        session.presentRecoveryKey(formattedKey, isOnboarding)
    }

    private suspend fun signedIn(tokens: TokenPairDto): Result<MeDto> = runCatchingIo {
        val owner = cachedMe()?.userId
        if (owner != null && owner != accountOf(tokens.accessToken)) clearData()
        session.onSignedIn(tokens)
        refreshMe().getOrThrow()
    }

    // ------------------------------------------------------------------ account & security

    suspend fun reauthStart() = runCatchingIo { api.reauthStart() }

    suspend fun reauthFinish(challengeId: String, scope: String, response: JsonObject) =
        runCatchingIo { api.reauthFinish(ReauthFinishRequest(challengeId, scope, response)).reauthToken }

    suspend fun changeUsername(newUsername: String, reauthToken: String): Result<MeDto> = runCatchingIo {
        api.changeUsername(ChangeUsernameRequest(newUsername, reauthToken))
        refreshMe().getOrThrow()
    }

    suspend fun listPasskeys(): Result<List<PasskeyInfoDto>> = runCatchingIo { api.passkeys() }

    suspend fun addPasskeyStart(reauthToken: String) =
        runCatchingIo { api.addPasskeyStart(ReauthTokenRequest(reauthToken)) }

    suspend fun addPasskeyFinish(challengeId: String, response: JsonObject, label: String? = null): Result<PasskeyInfoDto> =
        runCatchingIo {
            val created = api.addPasskeyFinish(PasskeyCredentialFinishRequest(challengeId, response, label))
            runCatchingIo { refreshMe() }
            created
        }

    suspend fun removePasskey(passkeyId: String, reauthToken: String): Result<Unit> = runCatchingIo {
        api.removePasskey(passkeyId, reauthToken)
        runCatchingIo { refreshMe() }
    }.map {}

    suspend fun listSessions(): Result<List<ActiveSessionDto>> = runCatchingIo { api.sessions() }

    suspend fun revokeSession(sessionId: String): Result<Unit> = runCatchingIo {
        api.revokeSession(sessionId)
    }.map {}

    suspend fun revokeOtherSessions(): Result<Int> = runCatchingIo {
        api.revokeOtherSessions().revokedCount
    }

    suspend fun recoveryKeyStatus(): Result<RecoveryKeyStatusDto> = runCatchingIo { api.recoveryKeyStatus() }

    suspend fun regenerateRecoveryKey(reauthToken: String): Result<String> = runCatchingIo {
        val res = api.regenerateRecoveryKey(ReauthTokenRequest(reauthToken))
        session.presentRecoveryKey(res.recoveryKey, isOnboarding = false)
        res.recoveryKey
    }

    // ------------------------------------------------------------------ onboarding
    suspend fun saveProfile(username: String, avatarId: String, birthYear: Int) =
        runCatchingIo { api.saveProfile(ProfileRequest(username.trim(), avatarId, "friends", birthYear)); refreshMe().getOrThrow() }

    suspend fun saveSettings(req: SettingsRequest) = runCatchingIo { api.saveSettings(req); refreshMe().getOrThrow() }

    private val zoneLock = Mutex()
    @Volatile private var refusedZone: String? = null

    suspend fun syncTimezone(zone: String = ZoneId.systemDefault().id): Boolean = zoneLock.withLock {
        val stored = cachedMe()?.settings?.timezone ?: return@withLock false
        if (stored == zone) return@withLock true
        if (zone == refusedZone) return@withLock false
        runCatchingIo { api.saveTimezone(TimezoneRequest(zone)) }
            .onSuccess { refreshMe() }
            .onFailure { if ((it as? HttpException)?.code() == 400) refusedZone = zone }
            .isSuccess
    }

    suspend fun awakening(req: AwakeningRequest): Result<AwakeningResultDto> = runCatchingIo {
        val r = api.awakening(req)
        quests.clearAll()
        r
    }

    suspend fun finishAwakening(): Result<MeDto> = runCatchingIo {
        quests.refresh()
        refreshMe().getOrThrow()
    }

    // titles
    suspend fun titles(): Result<List<TitleDto>> = runCatchingIo { api.titles().titles }
    suspend fun equipTitle(id: String?) = runCatchingIo { api.equipTitle(EquipTitleRequest(id)); refreshMe().getOrThrow() }
    fun seenTitleIds(): Set<String> = titleSeen.seenIds()
    fun markTitlesSeen(ids: Collection<String>) = titleSeen.markSeen(ids)

    // privacy
    suspend fun setAiTuning(enabled: Boolean) = runCatchingIo { api.setAiTuning(AiTuningRequest(enabled)); refreshMe().getOrThrow() }
    suspend fun setAiPersonal(enabled: Boolean) = runCatchingIo { api.setAiPersonal(AiTuningRequest(enabled)); refreshMe().getOrThrow() }
    suspend fun exportData(): Result<String> = runCatchingIo { api.export().string() }

    suspend fun deleteAccount(reauthToken: String): Result<Unit> = runCatchingIo {
        api.deleteAccount(reauthToken)
        clearLocal()
    }

    suspend fun saveBeforeSignOut(): Boolean {
        withTimeoutOrNull(SAVE_BEFORE_SIGN_OUT_MS) { quests.sync() }
        return quests.pendingCount.first() == 0
    }

    suspend fun signOut() {
        session.refreshToken()?.let { runCatchingIo { api.logout(RefreshRequest(it)) } }
        clearLocal()
    }

    private suspend fun clearLocal() {
        session.signOut()
        clearData()
    }

    private suspend fun clearData() {
        quests.clearAll()
        dao.clearSnapshot()
        shared.clear()
        appLock.clear()
        titleSeen.clear()
    }

    private companion object {
        const val SAVE_BEFORE_SIGN_OUT_MS = 12_000L
    }
}
