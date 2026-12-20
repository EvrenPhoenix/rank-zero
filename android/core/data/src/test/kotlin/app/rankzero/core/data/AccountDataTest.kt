package app.rankzero.core.data

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.auth.accountOf
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.DeleteAccountRequest
import app.rankzero.core.data.network.LoginPasswordRequest
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.RegisterPasswordRequest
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/** An access token shaped like the server's; the phone reads its claims and never checks the signature. */
private fun tokenFor(account: String): String {
    val enc = Base64.getUrlEncoder().withoutPadding()
    fun part(s: String) = enc.encodeToString(s.toByteArray())
    return part("""{"alg":"HS256","typ":"JWT"}""") + "." + part("""{"sub":"$account","iss":"rank-zero"}""") + ".signature"
}

private fun meOf(account: String, authMethod: String? = null) =
    MeDto(userId = account, accountUsername = account, authMethod = authMethod, awakened = true, today = "2026-12-13")

/** The calls signing in, syncing and signing out make; offline, each fails like a phone without signal. */
private class AccountServer {
    var account = "kestrel"
    var authMethod: String? = null
    var expectedOwnershipPassword = "OwnerVault77"
    var online = true
    val synced = mutableListOf<String>()
    val api: RankZeroApi = Proxy.newProxyInstance(RankZeroApi::class.java.classLoader, arrayOf(RankZeroApi::class.java)) { _, m, args ->
        if (!online) throw IOException("offline")
        when (m.name) {
            "signInWithGoogle" -> TokenPairDto(tokenFor(account), "refresh-$account", 900)
            "registerWithPassword" -> {
                val req = args[0] as RegisterPasswordRequest
                account = req.username.lowercase()
                authMethod = "password"
                TokenPairDto(tokenFor(account), "refresh-$account", 900, isNewUser = true)
            }
            "loginWithPassword" -> {
                val req = args[0] as LoginPasswordRequest
                account = req.username.lowercase()
                authMethod = "password"
                TokenPairDto(tokenFor(account), "refresh-$account", 900)
            }
            "changeAccountPassword", "changeOwnershipPassword" ->
                TokenPairDto(tokenFor(account), "refresh-rotated-$account", 900)
            "me" -> meOf(account, authMethod)
            "sync" -> (args[0] as SyncRequest).ops.map { it.opId }.let { ids ->
                synced += ids
                SyncResponseDto(applied = ids, skipped = emptyList(), events = emptyList(), quests = emptyList())
            }
            "deleteAccountWithPassword" -> {
                val req = args[0] as DeleteAccountRequest
                if (req.ownershipPassword != expectedOwnershipPassword) {
                    val body = """{"error":{"code":"unauthorized","message":"Incorrect ownership password.","requestId":"r1"}}"""
                        .toResponseBody("application/json".toMediaType())
                    throw HttpException(Response.error<Any>(401, body))
                }
                Unit
            }
            "logout", "deleteAccount" -> Unit
            else -> error("unexpected call ${m.name}")
        }
    } as RankZeroApi
}

/** Training done offline lives only on the phone until it syncs: it must never be lost or reach another account. */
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

    /** An export the Challenger shared from this phone, as Settings writes it. */
    private suspend fun exported() = SharedFiles(sharedDir).write("rank-zero-export.json") { it.write("{}".toByteArray()) }

    /** The phone as [account] left it: their profile, and one set done offline that hasn't synced. */
    private suspend fun phoneOf(account: String, authMethod: String? = null) {
        dao.upsertSnapshot(SnapshotEntity(meJson = json.encodeToString(MeDto.serializer(), meOf(account, authMethod)), updatedAtMillis = 0L))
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
        assertThat(repo.loginWithPassword("Wren", "AlphaPass99").isSuccess).isTrue()
        assertThat(dao.pendingOps()).isEmpty()
        assertThat(repo.cachedMe()!!.userId).isEqualTo("wren")
        quests.sync()
        assertThat(server.synced).isEmpty()
    }

    @Test
    fun `files shared from the phone go with its data`() = runTest {
        // The export holds email, check-ins and chat: it must not outlive the Challenger on this phone.
        phoneOf("kestrel")
        val file = exported()
        assertThat(repo.loginWithPassword("Kestrel", "AlphaPass99").isSuccess).isTrue() // the same Challenger keeps it
        assertThat(file.exists()).isTrue()

        server.account = "wren" // another Challenger signs in on this phone
        assertThat(repo.loginWithPassword("Wren", "AlphaPass99").isSuccess).isTrue()
        assertThat(file.exists()).isFalse()

        exported()
        repo.signOut()
        assertThat(sharedDir.listFiles().orEmpty()).isEmpty()

        exported()
        assertThat(repo.deleteAccount("OwnerVault77").isSuccess).isTrue()
        assertThat(sharedDir.listFiles().orEmpty()).isEmpty()
    }

    @Test
    fun `wrong ownership password keeps local data intact on failed account deletion`() = runTest {
        phoneOf("kestrel", authMethod = "password")
        val res = repo.deleteAccount("WrongOwner99")
        assertThat(res.isFailure).isTrue()
        assertThat(repo.cachedMe()!!.userId).isEqualTo("kestrel")
        assertThat(dao.pendingOps()).hasSize(1)

        assertThat(repo.deleteAccount("OwnerVault77").isSuccess).isTrue()
        assertThat(repo.cachedMe()).isNull()
        assertThat(dao.pendingOps()).isEmpty()
    }

    @Test
    fun `the same Challenger signing back in keeps it, and it syncs`() = runTest {
        phoneOf("kestrel")
        assertThat(repo.loginWithPassword("Kestrel", "AlphaPass99").isSuccess).isTrue()
        assertThat(dao.pendingOps().map { it.opId }).containsExactly("set-1")
        assertThat(quests.sync().isSuccess).isTrue()
        assertThat(server.synced).containsExactly("set-1")
    }

    @Test
    fun `password rotation succeeds without wiping cached data`() = runTest {
        phoneOf("kestrel", authMethod = "password")
        assertThat(repo.changeAccountPassword("OwnerVault77", "BetaPass2026").isSuccess).isTrue()
        assertThat(repo.changeOwnershipPassword("OwnerVault77", "BetaPass2026", "NewVault999").isSuccess).isTrue()
        assertThat(repo.cachedMe()!!.userId).isEqualTo("kestrel")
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
