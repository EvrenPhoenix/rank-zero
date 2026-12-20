package app.rankzero.core.data.repository

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.accountOf
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.AiTuningRequest
import app.rankzero.core.data.network.AwakeningRequest
import app.rankzero.core.data.network.AwakeningResultDto
import app.rankzero.core.data.network.ChangeAccountPasswordRequest
import app.rankzero.core.data.network.ChangeOwnershipPasswordRequest
import app.rankzero.core.data.network.DeleteAccountRequest
import app.rankzero.core.data.network.EquipTitleRequest
import app.rankzero.core.data.network.GoogleSignInRequest
import app.rankzero.core.data.network.LoginPasswordRequest
import app.rankzero.core.data.network.MagicLinkRequest
import app.rankzero.core.data.network.MagicVerifyRequest
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.ProfileRequest
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.RefreshRequest
import app.rankzero.core.data.network.RegisterPasswordRequest
import app.rankzero.core.data.network.ResetPasswordRequest
import app.rankzero.core.data.network.SettingsRequest
import app.rankzero.core.data.network.TimezoneRequest
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.network.TokenPairDto
import app.rankzero.core.data.network.UsernameAvailabilityDto
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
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
        return "Server error (${code()})"
    }
    return "No connection. Try again when you're online."
}

@Singleton
class PlayerRepository @Inject constructor(
    private val api: RankZeroApi,
    private val dao: GameDao,
    private val json: Json,
    private val session: SessionManager,
    private val quests: QuestRepository,
    private val clock: Clock,
    private val shared: SharedFiles,
) {
    val me: Flow<MeDto?> = dao.observeSnapshot().map { s -> s?.let(::decodeMe) }

    suspend fun cachedMe(): MeDto? = dao.snapshot()?.let(::decodeMe)

    private fun decodeMe(s: SnapshotEntity): MeDto? =
        runCatching { json.decodeFromString(MeDto.serializer(), s.meJson) }.getOrNull()

    suspend fun refreshMe(): Result<MeDto> = runCatchingIo {
        api.me().also { dao.upsertSnapshot(SnapshotEntity(meJson = json.encodeToString(MeDto.serializer(), it), updatedAtMillis = clock.nowMillis())) }
    }

    // auth (temporary modular username + dual-password testing system)
    suspend fun checkUsernameAvailable(username: String): Result<UsernameAvailabilityDto> =
        runCatchingIo { api.checkUsernameAvailable(username) }

    suspend fun registerWithPassword(username: String, accountPassword: String, ownershipPassword: String): Result<MeDto> =
        signedIn { api.registerWithPassword(RegisterPasswordRequest(username, accountPassword, ownershipPassword)) }

    suspend fun loginWithPassword(username: String, accountPassword: String): Result<MeDto> =
        signedIn { api.loginWithPassword(LoginPasswordRequest(username.trim(), accountPassword)) }

    suspend fun resetAccountPassword(username: String, ownershipPassword: String, newAccountPassword: String): Result<Unit> =
        runCatchingIo {
            api.resetAccountPassword(ResetPasswordRequest(username.trim(), ownershipPassword, newAccountPassword))
        }.map {}

    suspend fun changeAccountPassword(ownershipPassword: String, newAccountPassword: String): Result<Unit> =
        runCatchingIo {
            val tokens = api.changeAccountPassword(ChangeAccountPasswordRequest(ownershipPassword, newAccountPassword))
            session.onSignedIn(tokens)
        }

    suspend fun changeOwnershipPassword(
        currentOwnershipPassword: String,
        accountPassword: String,
        newOwnershipPassword: String,
    ): Result<Unit> = runCatchingIo {
        val tokens = api.changeOwnershipPassword(
            ChangeOwnershipPasswordRequest(currentOwnershipPassword, accountPassword, newOwnershipPassword),
        )
        session.onSignedIn(tokens)
    }

    // Temporarily unused while username + dual-password auth replaces Google Sign-In; kept for easy reinstatement.
    @Suppress("unused")
    suspend fun signInWithGoogle(idToken: String) = signedIn { api.signInWithGoogle(GoogleSignInRequest(idToken)) }
    suspend fun requestMagicLink(email: String) = runCatchingIo { api.requestMagicLink(MagicLinkRequest(email)) }
    suspend fun verifyMagicLink(token: String) = signedIn { api.verifyMagicLink(MagicVerifyRequest(token.trim())) }

    private suspend fun signedIn(call: suspend () -> TokenPairDto): Result<MeDto> = runCatchingIo {
        val tokens = call()
        // The phone may still hold another Challenger's data: their session ended, then someone else
        // signed in here. It goes before the new session starts, so their training waiting to sync is
        // never sent to this account. The same Challenger keeps theirs, and it syncs as usual.
        val owner = cachedMe()?.userId
        if (owner != null && owner != accountOf(tokens.accessToken)) clearData()
        session.onSignedIn(tokens)
        refreshMe().getOrThrow()
    }

    // onboarding
    suspend fun saveProfile(username: String, avatarId: String, birthYear: Int) =
        runCatchingIo { api.saveProfile(ProfileRequest(username.trim(), avatarId, "friends", birthYear)); refreshMe().getOrThrow() }

    suspend fun saveSettings(req: SettingsRequest) = runCatchingIo { api.saveSettings(req); refreshMe().getOrThrow() }

    private val zoneLock = Mutex()
    @Volatile private var refusedZone: String? = null

    /**
     * Keeps the server's time zone, and so its "today", in step with the phone's after travel or a
     * move. Sends only when they differ, once onboarding has set one; a zone the server refused is
     * not sent again in this run. True when the server follows [zone].
     */
    suspend fun syncTimezone(zone: String = ZoneId.systemDefault().id): Boolean = zoneLock.withLock {
        val stored = cachedMe()?.settings?.timezone ?: return@withLock false
        if (stored == zone) return@withLock true
        if (zone == refusedZone) return@withLock false
        runCatchingIo { api.saveTimezone(TimezoneRequest(zone)) }
            .onSuccess { refreshMe() }
            .onFailure { if ((it as? HttpException)?.code() == 400) refusedZone = zone }
            .isSuccess
    }

    /** Submits the test; the result screen shows before [finishAwakening] moves the app on. */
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

    // privacy
    /** System tuning (AI) is opt-in: nothing is sent to the AI provider unless this is on. */
    suspend fun setAiTuning(enabled: Boolean) = runCatchingIo { api.setAiTuning(AiTuningRequest(enabled)); refreshMe().getOrThrow() }

    /** Personalisation: System tuning also sends goals, limitations and the note. The server needs System tuning on. */
    suspend fun setAiPersonal(enabled: Boolean) = runCatchingIo { api.setAiPersonal(AiTuningRequest(enabled)); refreshMe().getOrThrow() }

    suspend fun exportData(): Result<String> = runCatchingIo { api.export().string() }

    suspend fun deleteAccount(ownershipPassword: String? = null): Result<Unit> = runCatchingIo {
        if (ownershipPassword != null || cachedMe()?.authMethod == "password") {
            api.deleteAccountWithPassword(DeleteAccountRequest(ownershipPassword))
        } else {
            api.deleteAccount()
        }
        clearLocal()
    }

    /**
     * Sends training still waiting on this phone, since signing out clears the phone. True when
     * nothing is left; false when some couldn't be sent (offline), so the Challenger can choose
     * to wait rather than lose it.
     */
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

    /** All this phone keeps of one Challenger: quests, training waiting to sync, notices, profile, shared files. */
    private suspend fun clearData() {
        quests.clearAll()
        dao.clearSnapshot()
        shared.clear()
    }

    private companion object {
        /** How long sign-out waits for the server before asking (a connection attempt alone may take 10 s). */
        const val SAVE_BEFORE_SIGN_OUT_MS = 12_000L
    }
}
