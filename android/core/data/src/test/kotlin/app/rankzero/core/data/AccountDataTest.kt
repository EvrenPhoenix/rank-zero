package app.rankzero.core.data

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.auth.accountOf
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.AuthResultWithRecoveryDto
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.PasskeyInfoDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.SyncOpDto
import app.rankzero.core.data.network.SyncRequest
import app.rankzero.core.data.network.SyncResponseDto
import app.rankzero.core.data.network.TokenPairDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

private fun tokenFor(account: String): String {
    val enc = Base64.getUrlEncoder().withoutPadding()
    fun part(s: String) = enc.encodeToString(s.toByteArray())
    return part("""{"alg":"HS256","typ":"JWT"}""") + "." + part("""{"sub":"$account","sid":"sess-$account","iss":"rank-zero"}""") + ".signature"
}

private fun meOf(account: String) =
    MeDto(userId = account, username = account, passkeyCount = 1, recoveryKeyConfirmed = true, awakened = true, today = "2026-12-13")

private class AccountServer {
    var account = "kestrel"
    var expectedReauth = "valid-reauth-token-1234567890"
    var online = true
    val synced = mutableListOf<String>()
    val api: RankZeroApi = Proxy.newProxyInstance(RankZeroApi::class.java.classLoader, arrayOf(RankZeroApi::class.java)) { _, m, args ->
        if (!online) throw IOException("offline")
        when (m.name) {
            "registerFinish" -> AuthResultWithRecoveryDto(
                accessToken = tokenFor(account),
                refreshToken = "refresh-$account",
                expiresIn = 900,
                sessionId = "sess-$account",
                isNewUser = true,
                username = account,
                passkey = PasskeyInfoDto("pk-1", "Pixel", "multiDevice", true, 1L, 1L),
                recoveryKey = "K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA",
            )
            "loginFinish" -> TokenPairDto(tokenFor(account), "refresh-$account", 900, "sess-$account")
            "confirmRecoveryKey" -> app.rankzero.core.data.network.ConfirmRecoveryKeyResponse(true)
            "me" -> meOf(account)
            "sync" -> (args[0] as SyncRequest).ops.map { it.opId }.let { ids ->
                synced += ids
                SyncResponseDto(applied = ids, skipped = emptyList(), events = emptyList(), quests = emptyList())
            }
            "deleteAccount" -> {
                val token = args[0] as String
                if (token != expectedReauth) {
                    val body = """{"error":{"code":"unauthorized","message":"Fresh passkey confirmation required.","requestId":"r1"}}"""
                        .toResponseBody("application/json".toMediaType())
                    throw HttpException(Response.error<Any>(401, body))
                }
                Unit
            }
            "logout" -> Unit
            else -> error("unexpected call ${m.name}")
        }
    } as RankZeroApi
}

class AccountDataTest {
    private val server = AccountServer()
    private val dao = FakeDao()
    private val session = SessionManager(
        object : TokenStore {
            override suspend fun readRefreshToken(): String? = null
            override suspend fun writeRefreshToken(token: String?) = Unit
        },
        Proxy.newProxyInstance(AuthRefreshApi::class.java.classLoader, arrayOf(AuthRefreshApi::class.java)) { _, m, _ -> error("unexpected call ${m.name}") } as AuthRefreshApi,
    )
    private val quests = QuestRepository(server.api, dao, json, gameData, {}, { 0L }, FakeTransaction(dao))
    private val sharedDir = createTempDirectory("shared").toFile()
    private val repo = PlayerRepository(server.api, dao, json, session, quests, { 0L }, SharedFiles(sharedDir))

    private suspend fun exported() = SharedFiles(sharedDir).write("rank-zero-export.json") { it.write("{}".toByteArray()) }

    private suspend fun phoneOf(account: String) {
        dao.upsertSnapshot(SnapshotEntity(meJson = json.encodeToString(MeDto.serializer(), meOf(account)), updatedAtMillis = 0L))
        val set = SyncOpDto("set-1", "set_done", "2026-12-12", position = 0, setIndex = 0, amount = 8)
        dao.addOp(PendingOpEntity("set-1", json.encodeToString(SyncOpDto.serializer(), set), 1L))
    }

    @Test
    fun `the account is read from the access token`() {
        assertThat(accountOf(tokenFor("kestrel"))).isEqualTo("kestrel")
        assertThat(accountOf("not a token")).isNull()
    }

    @Test
    fun `another Challenger's unsynced training never reaches the account signing in`() = runTest {
        phoneOf("kestrel")
        server.account = "wren"
        assertThat(repo.loginFinish("ch-1", buildJsonObject {}).isSuccess).isTrue()
        assertThat(dao.pendingOps()).isEmpty()
        assertThat(repo.cachedMe()!!.userId).isEqualTo("wren")
        quests.sync()
        assertThat(server.synced).isEmpty()
    }

    @Test
    fun `registration stages the 32-char recovery key in memory until confirmed`() = runTest {
        server.account = "nova"
        assertThat(repo.registerFinish("ch-1", buildJsonObject {}).isSuccess).isTrue()
        assertThat(repo.pendingRecoveryKey.value).isEqualTo("K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA")
        repo.confirmAndDismissRecoveryKey()
        assertThat(repo.pendingRecoveryKey.value).isNull()
    }

    @Test
    fun `files shared from the phone go with its data on switch, sign-out and delete`() = runTest {
        phoneOf("kestrel")
        val file = exported()
        assertThat(repo.loginFinish("ch-1", buildJsonObject {}).isSuccess).isTrue()
        assertThat(file.exists()).isTrue()

        server.account = "wren"
        assertThat(repo.loginFinish("ch-2", buildJsonObject {}).isSuccess).isTrue()
        assertThat(file.exists()).isFalse()

        exported()
        repo.signOut()
        assertThat(sharedDir.listFiles().orEmpty()).isEmpty()

        exported()
        assertThat(repo.deleteAccount(server.expectedReauth).isSuccess).isTrue()
        assertThat(sharedDir.listFiles().orEmpty()).isEmpty()
    }

    @Test
    fun `failed reauth keeps local data intact on account deletion`() = runTest {
        phoneOf("kestrel")
        val res = repo.deleteAccount("wrong-token")
        assertThat(res.isFailure).isTrue()
        assertThat(repo.cachedMe()!!.userId).isEqualTo("kestrel")
        assertThat(dao.pendingOps()).hasSize(1)

        assertThat(repo.deleteAccount(server.expectedReauth).isSuccess).isTrue()
        assertThat(repo.cachedMe()).isNull()
        assertThat(dao.pendingOps()).isEmpty()
    }

    @Test
    fun `sign-out sends unsynced training first, and keeps what it couldn't send`() = runTest {
        phoneOf("kestrel")
        server.online = false
        assertThat(repo.saveBeforeSignOut()).isFalse()
        assertThat(dao.pendingOps()).hasSize(1)
        server.online = true
        assertThat(repo.saveBeforeSignOut()).isTrue()
        assertThat(server.synced).containsExactly("set-1")
        assertThat(dao.pendingOps()).isEmpty()
    }
}
