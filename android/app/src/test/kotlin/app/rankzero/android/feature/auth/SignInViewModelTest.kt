package app.rankzero.android.feature.auth

import android.content.Context
import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.database.CelebrationEntity
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.QuestEntity
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.AuthResultWithRecoveryDto
import app.rankzero.core.data.network.ChallengeOptionsDto
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.PasskeyInfoDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.RecoveryChallengeDto
import app.rankzero.core.data.network.TokenPairDto
import app.rankzero.core.data.network.UsernameAvailabilityDto
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.data.repository.WriteTransaction
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.lang.reflect.Proxy
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private fun testJwt(sub: String): String {
    val enc = Base64.getUrlEncoder().withoutPadding()
    return "${enc.encodeToString("""{"alg":"HS256"}""".toByteArray())}.${enc.encodeToString("""{"sub":"$sub"}""".toByteArray())}.sig"
}

private class MemDao : GameDao {
    private val snap = MutableStateFlow<SnapshotEntity?>(null)
    override fun observeQuest(date: String): Flow<QuestEntity?> = MutableStateFlow(null)
    override suspend fun quest(date: String): QuestEntity? = null
    override suspend fun questsBefore(date: String): List<QuestEntity> = emptyList()
    override suspend fun upsertQuest(q: QuestEntity) = Unit
    override suspend fun pendingOps(): List<PendingOpEntity> = emptyList()
    override fun observePendingCount(): Flow<Int> = MutableStateFlow(0)
    override suspend fun addOp(op: PendingOpEntity) = Unit
    override suspend fun deleteOps(ids: List<String>) = Unit
    override fun observeSnapshot(): Flow<SnapshotEntity?> = snap
    override suspend fun snapshot(): SnapshotEntity? = snap.value
    override suspend fun upsertSnapshot(s: SnapshotEntity) { snap.value = s }
    override fun observeNextCelebration(): Flow<CelebrationEntity?> = MutableStateFlow(null)
    override suspend fun addCelebration(c: CelebrationEntity) = Unit
    override suspend fun deleteCelebration(id: Long) = Unit
    override suspend fun clearQuests() = Unit
    override suspend fun clearOps() = Unit
    override suspend fun clearSnapshot() { snap.value = null }
    override suspend fun clearCelebrations() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SignInViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val taken = mutableSetOf("knox")
    private val checkedNames = mutableListOf<String>()
    private var checkOverride: ((String) -> UsernameAvailabilityDto)? = null
    private var nextCreateOutcome: PasskeyOutcome = PasskeyOutcome.Success(buildJsonObject {})
    private var nextGetOutcome: PasskeyOutcome = PasskeyOutcome.Success(buildJsonObject {})
    private lateinit var player: PlayerRepository
    private lateinit var vm: AuthViewModel
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }
        val api = Proxy.newProxyInstance(RankZeroApi::class.java.classLoader, arrayOf(RankZeroApi::class.java)) { _, m, args ->
            when (m.name) {
                "checkUsernameAvailable" -> {
                    val u = args[0] as String
                    checkedNames += u
                    checkOverride?.let { return@newProxyInstance it(u) }
                    val isTaken = u.lowercase() in taken
                    UsernameAvailabilityDto(
                        username = u,
                        available = !isTaken,
                        valid = true,
                        code = if (isTaken) "taken" else "ok",
                        message = if (isTaken) "Username already taken" else "Username available",
                    )
                }
                "registerStart" -> ChallengeOptionsDto("ch-reg", 9999999999L, buildJsonObject {})
                "registerFinish" -> AuthResultWithRecoveryDto(
                    testJwt("u-1"), "ref-1", 900, "s-1", true, "Blade99",
                    PasskeyInfoDto("pk-1", "Phone", "multiDevice", true, 1L, 1L),
                    "K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA",
                )
                "loginStart" -> ChallengeOptionsDto("ch-login", 9999999999L, buildJsonObject {})
                "loginFinish" -> TokenPairDto(testJwt("u-1"), "ref-2", 900, "s-2", false)
                "recoverStart" -> RecoveryChallengeDto("ch-rec", 9999999999L, "Blade99", buildJsonObject {})
                "recoverFinish" -> AuthResultWithRecoveryDto(
                    testJwt("u-1"), "ref-3", 900, "s-3", false, "Blade99",
                    PasskeyInfoDto("pk-2", "Recovered", "multiDevice", true, 2L, 2L),
                    "M2NB-7VCX-9LKJ-4HGF-5DSA-8POU-3YTQ-6WER".replace('O', 'Z'),
                )
                "me" -> MeDto("u-1", "Blade99", 1, false, 1L, null, null, false, false, "2026-12-20", null)
                else -> error("unexpected ${m.name}")
            }
        } as RankZeroApi
        val refreshApi = Proxy.newProxyInstance(AuthRefreshApi::class.java.classLoader, arrayOf(AuthRefreshApi::class.java)) { _, m, _ ->
            error("unexpected ${m.name}")
        } as AuthRefreshApi
        val dao = MemDao()
        val session = SessionManager(
            object : TokenStore {
                override suspend fun readRefreshToken(): String? = null
                override suspend fun writeRefreshToken(token: String?) = Unit
            },
            refreshApi,
        )
        val gameData = GameData(RuntimeEnvironment.getApplication())
        val quests = QuestRepository(api, dao, json, gameData, {}, { 0L }, WriteTransaction { it() })
        player = PlayerRepository(api, dao, json, session, quests, { 0L }, SharedFiles(createTempDirectory("s").toFile()))
        val fakePasskey = object : PasskeyClient {
            override suspend fun createPasskey(context: Context, optionsJson: JsonObject): PasskeyOutcome = nextCreateOutcome
            override suspend fun getPasskey(context: Context, optionsJson: JsonObject): PasskeyOutcome = nextGetOutcome
        }
        vm = AuthViewModel(player, fakePasskey)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `debounces real-time username checks and reports available or taken`() = runTest {
        vm.navigate(AuthScreenMode.CREATE_ACCOUNT)
        vm.onUsernameChanged("k")
        vm.onUsernameChanged("kn")
        vm.onUsernameChanged("knox")
        advanceTimeBy(400)
        advanceUntilIdle()
        assertThat(checkedNames).containsExactly("knox")
        assertThat(vm.ui.value.usernameStatus).isInstanceOf(UsernameStatus.Taken::class.java)

        vm.onUsernameChanged("Blade99")
        advanceTimeBy(400)
        advanceUntilIdle()
        assertThat(vm.ui.value.usernameStatus).isInstanceOf(UsernameStatus.Available::class.java)
    }

    @Test
    fun `cancelled passkey creation leaves reassuring notice without error`() = runTest {
        vm.navigate(AuthScreenMode.CREATE_ACCOUNT)
        vm.onUsernameChanged("Blade99")
        advanceTimeBy(400)
        advanceUntilIdle()

        nextCreateOutcome = PasskeyOutcome.Cancelled
        vm.createAccount(context)
        advanceUntilIdle()
        assertThat(vm.ui.value.error).isNull()
        assertThat(vm.ui.value.notice).contains("cancelled")
        assertThat(vm.ui.value.busy).isFalse()
    }

    @Test
    fun `successful registration stages 32-char recovery key in memory`() = runTest {
        vm.navigate(AuthScreenMode.CREATE_ACCOUNT)
        vm.onUsernameChanged("Blade99")
        advanceTimeBy(400)
        advanceUntilIdle()

        nextCreateOutcome = PasskeyOutcome.Success(buildJsonObject {})
        vm.createAccount(context)
        advanceUntilIdle()
        assertThat(player.pendingRecoveryKey.value).isEqualTo("K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA")
    }

    @Test
    fun `discoverable sign-in handles success and missing passkey gracefully`() = runTest {
        vm.navigate(AuthScreenMode.SIGN_IN)
        nextGetOutcome = PasskeyOutcome.Failure("No passkey was found for Rank Zero on this device.")
        vm.signInWithPasskey(context)
        advanceUntilIdle()
        assertThat(vm.ui.value.error).contains("No passkey")

        nextGetOutcome = PasskeyOutcome.Success(buildJsonObject {})
        vm.signInWithPasskey(context)
        advanceUntilIdle()
        assertThat(vm.ui.value.error).isNull()
        assertThat(player.cachedMe()?.username).isEqualTo("Blade99")
    }

    @Test
    fun `account recovery normalises key and stages replacement 32-char recovery key`() = runTest {
        vm.navigate(AuthScreenMode.RECOVER)
        vm.onUsernameChanged("Blade99")
        vm.onRecoveryKeyChanged("k7xm 9pqr 4twn 8hdf 6zby 3vjk 5mrc 2xga")
        nextCreateOutcome = PasskeyOutcome.Success(buildJsonObject {})
        vm.recoverAccount(context)
        advanceUntilIdle()
        assertThat(vm.ui.value.error).isNull()
        assertThat(player.pendingRecoveryKey.value).hasLength(39) // 32 chars + 7 hyphens
    }

    @Test
    fun `surfaces HTTP 429 as RateLimited and never labels errors or malformed responses as taken`() = runTest {
        vm.navigate(AuthScreenMode.CREATE_ACCOUNT)
        val rateLimitErr = RuntimeException("HTTP 429")
        vm.isRateLimited = { it === rateLimitErr }
        checkOverride = { throw rateLimitErr }
        vm.onUsernameChanged("Evren99")
        advanceTimeBy(400)
        advanceUntilIdle()
        assertThat(vm.ui.value.usernameStatus).isInstanceOf(UsernameStatus.RateLimited::class.java)
        assertThat((vm.ui.value.usernameStatus as UsernameStatus.RateLimited).message)
            .isEqualTo("Too many requests. Please try again shortly.")

        // Generic server/network error must report Error, never Taken.
        checkOverride = { throw RuntimeException("HTTP 500") }
        vm.retryAvailabilityCheck()
        advanceTimeBy(400)
        advanceUntilIdle()
        assertThat(vm.ui.value.usernameStatus).isInstanceOf(UsernameStatus.Error::class.java)

        // Malformed payload (valid=true, available=false, code="ok") must report Error, never Taken.
        checkOverride = { u -> UsernameAvailabilityDto(username = u, available = false, valid = true, code = "ok", message = "unexpected") }
        vm.retryAvailabilityCheck()
        advanceTimeBy(400)
        advanceUntilIdle()
        assertThat(vm.ui.value.usernameStatus).isInstanceOf(UsernameStatus.Error::class.java)
    }

    @Test
    fun `availability cache expires after TTL so freed usernames become available again`() = runTest {
        var fakeNow = 1_000_000L
        vm.nowMs = { fakeNow }
        vm.navigate(AuthScreenMode.CREATE_ACCOUNT)
        vm.onUsernameChanged("knox")
        advanceTimeBy(400)
        advanceUntilIdle()
        assertThat(vm.ui.value.usernameStatus).isInstanceOf(UsernameStatus.Taken::class.java)

        // Simulate reset/deletion freeing the name, then advance past 30s TTL.
        taken.clear()
        fakeNow += AuthViewModel.AVAILABILITY_CACHE_TTL_MS + 1L
        vm.onUsernameChanged("Knox")
        advanceTimeBy(400)
        advanceUntilIdle()
        assertThat(vm.ui.value.usernameStatus).isInstanceOf(UsernameStatus.Available::class.java)
    }
}
