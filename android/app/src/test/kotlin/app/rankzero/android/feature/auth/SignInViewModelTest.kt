package app.rankzero.android.feature.auth

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.database.CelebrationEntity
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.QuestEntity
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.AiPersonalResponse
import app.rankzero.core.data.network.AiTuningRequest
import app.rankzero.core.data.network.AiTuningResponse
import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.AwakeningRequest
import app.rankzero.core.data.network.AwakeningResultDto
import app.rankzero.core.data.network.ChangeAccountPasswordRequest
import app.rankzero.core.data.network.ChangeOwnershipPasswordRequest
import app.rankzero.core.data.network.ChatPageDto
import app.rankzero.core.data.network.DeleteAccountRequest
import app.rankzero.core.data.network.EquipTitleRequest
import app.rankzero.core.data.network.EquipTitleResponse
import app.rankzero.core.data.network.GameConfigDto
import app.rankzero.core.data.network.GoogleSignInRequest
import app.rankzero.core.data.network.HealthDto
import app.rankzero.core.data.network.JoinPartyRequest
import app.rankzero.core.data.network.LoginPasswordRequest
import app.rankzero.core.data.network.MagicLinkRequest
import app.rankzero.core.data.network.MagicLinkResponse
import app.rankzero.core.data.network.MagicVerifyRequest
import app.rankzero.core.data.network.MatchResultDto
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.PartyResponse
import app.rankzero.core.data.network.ProfileDto
import app.rankzero.core.data.network.ProfileRequest
import app.rankzero.core.data.network.QuestsDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.RefreshRequest
import app.rankzero.core.data.network.RegisterPasswordRequest
import app.rankzero.core.data.network.ReportRequest
import app.rankzero.core.data.network.ResetPasswordRequest
import app.rankzero.core.data.network.ResetPasswordResponse
import app.rankzero.core.data.network.SendChatRequest
import app.rankzero.core.data.network.SendChatResponse
import app.rankzero.core.data.network.SettingsDto
import app.rankzero.core.data.network.SettingsRequest
import app.rankzero.core.data.network.StatusDto
import app.rankzero.core.data.network.SyncRequest
import app.rankzero.core.data.network.SyncResponseDto
import app.rankzero.core.data.network.TimezoneRequest
import app.rankzero.core.data.network.TimezoneResponse
import app.rankzero.core.data.network.TitlesDto
import app.rankzero.core.data.network.TokenPairDto
import app.rankzero.core.data.network.UsernameAvailabilityDto
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private fun jwtFor(userId: String): String {
    val enc = Base64.getUrlEncoder().withoutPadding()
    fun part(s: String) = enc.encodeToString(s.toByteArray())
    return part("""{"alg":"HS256","typ":"JWT"}""") + "." + part("""{"sub":"$userId"}""") + ".sig"
}

private class InMemoryGameDao : GameDao {
    private val snap = MutableStateFlow<SnapshotEntity?>(null)
    override fun observeQuest(date: String): Flow<QuestEntity?> = flowOf(null)
    override suspend fun quest(date: String): QuestEntity? = null
    override suspend fun questsBefore(date: String): List<QuestEntity> = emptyList()
    override suspend fun upsertQuest(q: QuestEntity) = Unit
    override suspend fun pendingOps(): List<PendingOpEntity> = emptyList()
    override fun observePendingCount(): Flow<Int> = flowOf(0)
    override suspend fun addOp(op: PendingOpEntity) = Unit
    override suspend fun deleteOps(ids: List<String>) = Unit
    override fun observeSnapshot(): Flow<SnapshotEntity?> = snap
    override suspend fun snapshot(): SnapshotEntity? = snap.value
    override suspend fun upsertSnapshot(s: SnapshotEntity) { snap.value = s }
    override fun observeNextCelebration(): Flow<CelebrationEntity?> = flowOf(null)
    override suspend fun addCelebration(c: CelebrationEntity) = Unit
    override suspend fun deleteCelebration(id: Long) = Unit
    override suspend fun clearQuests() = Unit
    override suspend fun clearOps() = Unit
    override suspend fun clearSnapshot() { snap.value = null }
    override suspend fun clearCelebrations() = Unit
}

private class FakeAuthApi : RankZeroApi {
    var takenNames = setOf("takenuser")
    var delayedResponse: Pair<String, CompletableDeferred<UsernameAvailabilityDto>>? = null
    var failLoginWith: Throwable? = null
    var registeredUser: RegisterPasswordRequest? = null
    var lastReset: ResetPasswordRequest? = null

    override suspend fun checkUsernameAvailable(username: String): UsernameAvailabilityDto {
        delayedResponse?.takeIf { it.first == username }?.second?.let { return it.await() }
        val taken = username.lowercase() in takenNames
        return UsernameAvailabilityDto(
            username = username,
            available = !taken,
            valid = true,
            message = if (taken) "Username already taken" else "Username available",
        )
    }

    override suspend fun registerWithPassword(body: RegisterPasswordRequest): TokenPairDto {
        registeredUser = body
        return TokenPairDto(jwtFor("u1"), "rt-1", 900, isNewUser = true)
    }

    override suspend fun loginWithPassword(body: LoginPasswordRequest): TokenPairDto {
        failLoginWith?.let { throw it }
        return TokenPairDto(jwtFor(body.username.lowercase()), "rt-1", 900)
    }

    override suspend fun resetAccountPassword(body: ResetPasswordRequest): ResetPasswordResponse {
        lastReset = body
        return ResetPasswordResponse(reset = true)
    }

    override suspend fun me(): MeDto = MeDto(
        userId = registeredUser?.username?.lowercase() ?: "u1",
        accountUsername = registeredUser?.username ?: "IronWolf99",
        authMethod = "password",
        awakened = false,
        today = "2026-12-20",
    )

    override suspend fun health(): HealthDto = error("unused")
    override suspend fun config(): GameConfigDto = error("unused")
    override suspend fun signInWithGoogle(body: GoogleSignInRequest): TokenPairDto = error("unused")
    override suspend fun requestMagicLink(body: MagicLinkRequest): MagicLinkResponse = error("unused")
    override suspend fun verifyMagicLink(body: MagicVerifyRequest): TokenPairDto = error("unused")
    override suspend fun logout(body: RefreshRequest) = Unit
    override suspend fun saveProfile(body: ProfileRequest): ProfileDto = error("unused")
    override suspend fun saveSettings(body: SettingsRequest): SettingsDto = error("unused")
    override suspend fun saveTimezone(body: TimezoneRequest): TimezoneResponse = error("unused")
    override suspend fun awakening(body: AwakeningRequest): AwakeningResultDto = error("unused")
    override suspend fun status(): StatusDto = error("unused")
    override suspend fun quests(): QuestsDto = error("unused")
    override suspend fun sync(body: SyncRequest): SyncResponseDto = error("unused")
    override suspend fun titles(): TitlesDto = error("unused")
    override suspend fun equipTitle(body: EquipTitleRequest): EquipTitleResponse = error("unused")
    override suspend fun setAiTuning(body: AiTuningRequest): AiTuningResponse = error("unused")
    override suspend fun setAiPersonal(body: AiTuningRequest): AiPersonalResponse = error("unused")
    override suspend fun changeAccountPassword(body: ChangeAccountPasswordRequest): TokenPairDto = error("unused")
    override suspend fun changeOwnershipPassword(body: ChangeOwnershipPasswordRequest): TokenPairDto = error("unused")
    override suspend fun export(): ResponseBody = error("unused")
    override suspend fun deleteAccountWithPassword(body: DeleteAccountRequest) = error("unused")
    override suspend fun deleteAccount() = error("unused")
    override suspend fun party(): PartyResponse = error("unused")
    override suspend fun createParty(): PartyResponse = error("unused")
    override suspend fun joinParty(body: JoinPartyRequest): PartyResponse = error("unused")
    override suspend fun leaveParty() = error("unused")
    override suspend fun renewInvite(): PartyResponse = error("unused")
    override suspend fun removeMember(userId: String): PartyResponse = error("unused")
    override suspend fun findMatch(): MatchResultDto = error("unused")
    override suspend fun stopMatch() = error("unused")
    override suspend fun chat(before: Long?): ChatPageDto = error("unused")
    override suspend fun sendChat(body: SendChatRequest): SendChatResponse = error("unused")
    override suspend fun reportMessage(id: String, body: ReportRequest) = error("unused")
    override suspend fun block(userId: String) = error("unused")
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SignInViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var fakeApi: FakeAuthApi
    private lateinit var vm: SignInViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val json = Json { ignoreUnknownKeys = true }
        fakeApi = FakeAuthApi()
        val dao = InMemoryGameDao()
        val session = SessionManager(
            object : TokenStore {
                override suspend fun readRefreshToken(): String? = null
                override suspend fun writeRefreshToken(token: String?) = Unit
            },
            object : AuthRefreshApi {
                override suspend fun refresh(body: RefreshRequest): TokenPairDto = error("unused")
            },
        )
        val gameData = GameData(RuntimeEnvironment.getApplication())
        val quests = QuestRepository(fakeApi, dao, json, gameData, {}, { 0L }) { block -> block() }
        val repo = PlayerRepository(fakeApi, dao, json, session, quests, { 0L }, SharedFiles(createTempDirectory("rz-auth").toFile()))
        vm = SignInViewModel(repo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `debounced availability check reports available and already taken`() = runTest(dispatcher) {
        vm.setMode(AuthMode.REGISTER)
        vm.onUsernameChanged("IronWolf99")
        assertThat(vm.ui.value.usernameStatus).isEqualTo(UsernameStatus.Checking)

        advanceTimeBy(SignInViewModel.AVAILABILITY_DEBOUNCE_MS)
        runCurrent()
        assertThat(vm.ui.value.usernameStatus).isEqualTo(UsernameStatus.Available("IronWolf99", "Username available"))

        vm.onUsernameChanged("TakenUser")
        advanceTimeBy(SignInViewModel.AVAILABILITY_DEBOUNCE_MS)
        runCurrent()
        assertThat(vm.ui.value.usernameStatus).isEqualTo(UsernameStatus.Taken("TakenUser", "Username already taken"))
    }

    @Test
    fun `rapid typing drops stale availability responses`() = runTest(dispatcher) {
        val slow = CompletableDeferred<UsernameAvailabilityDto>()
        fakeApi.delayedResponse = "OldName1" to slow

        vm.setMode(AuthMode.REGISTER)
        vm.onUsernameChanged("OldName1")
        advanceTimeBy(SignInViewModel.AVAILABILITY_DEBOUNCE_MS)
        runCurrent()

        vm.onUsernameChanged("NewName2")
        advanceTimeBy(SignInViewModel.AVAILABILITY_DEBOUNCE_MS)
        runCurrent()
        assertThat(vm.ui.value.usernameStatus).isEqualTo(UsernameStatus.Available("NewName2", "Username available"))

        // Even if the older request completes late as "taken", it must not overwrite NewName2.
        slow.complete(UsernameAvailabilityDto("OldName1", available = false, valid = true, message = "Username already taken"))
        runCurrent()
        assertThat(vm.ui.value.usernameStatus).isEqualTo(UsernameStatus.Available("NewName2", "Username available"))
    }

    @Test
    fun `register rejects matching dual passwords and submits when valid`() = runTest(dispatcher) {
        vm.setMode(AuthMode.REGISTER)
        vm.onUsernameChanged("Cobalt77")
        advanceTimeBy(SignInViewModel.AVAILABILITY_DEBOUNCE_MS)
        runCurrent()

        vm.onAccountPasswordChanged("SamePass123")
        vm.onConfirmAccountPasswordChanged("SamePass123")
        vm.onOwnershipPasswordChanged("samepass123")
        vm.onConfirmOwnershipPasswordChanged("samepass123")
        vm.submitRegister()
        runCurrent()
        assertThat(fakeApi.registeredUser).isNull()
        assertThat(vm.ui.value.error).contains("different")

        vm.onOwnershipPasswordChanged("OwnerVault99")
        vm.onConfirmOwnershipPasswordChanged("OwnerVault99")
        vm.submitRegister()
        runCurrent()
        assertThat(fakeApi.registeredUser).isEqualTo(RegisterPasswordRequest("Cobalt77", "SamePass123", "OwnerVault99"))
        assertThat(vm.ui.value.error).isNull()
    }

    @Test
    fun `sign-in surfaces failures cleanly and clears busy state`() = runTest(dispatcher) {
        fakeApi.failLoginWith = IOException("offline")
        vm.onUsernameChanged("Cobalt77")
        vm.onAccountPasswordChanged("WrongPass1")
        vm.submitSignIn()
        runCurrent()
        assertThat(vm.ui.value.busy).isFalse()
        assertThat(vm.ui.value.error).isEqualTo("No connection. Try again when you're online.")
    }

    @Test
    fun `recover resets password and returns to sign-in with username prefilled`() = runTest(dispatcher) {
        vm.setMode(AuthMode.RECOVER)
        vm.onUsernameChanged("IronWolf99")
        vm.onOwnershipPasswordChanged("OwnerVault99")
        vm.onAccountPasswordChanged("NewAlpha88")
        vm.onConfirmAccountPasswordChanged("NewAlpha88")
        vm.submitRecover()
        runCurrent()

        assertThat(fakeApi.lastReset).isEqualTo(ResetPasswordRequest("IronWolf99", "OwnerVault99", "NewAlpha88"))
        assertThat(vm.ui.value.mode).isEqualTo(AuthMode.SIGN_IN)
        assertThat(vm.ui.value.username).isEqualTo("IronWolf99")
        assertThat(vm.ui.value.accountPassword).isEmpty()
        assertThat(vm.ui.value.notice).contains("Account password reset")
    }
}
