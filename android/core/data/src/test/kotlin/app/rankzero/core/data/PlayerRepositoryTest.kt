package app.rankzero.core.data

import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.TokenStore
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.AuthRefreshApi
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.SettingsDto
import app.rankzero.core.data.network.TimezoneRequest
import app.rankzero.core.data.network.TimezoneResponse
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.lang.reflect.Proxy
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

private fun me(zone: String?) = MeDto(
    userId = "u", awakened = zone != null, today = "2026-12-13",
    settings = zone?.let { SettingsDto(listOf("habit"), emptyList(), null, listOf(1, 3, 5), listOf(2, 4), "18:00", it, true, startDate = "2026-12-07") },
)

/** A server that knows one zone per Challenger; only the calls syncTimezone makes are allowed. */
private class ZoneServer {
    var zone = "Europe/Istanbul"
    var online = true
    var refuse = false
    val sent = mutableListOf<String>()
    val api: RankZeroApi = Proxy.newProxyInstance(RankZeroApi::class.java.classLoader, arrayOf(RankZeroApi::class.java)) { _, m, args ->
        if (!online) throw IOException("offline")
        when (m.name) {
            "saveTimezone" -> {
                val asked = (args[0] as TimezoneRequest).timezone
                sent += asked
                if (refuse) throw HttpException(Response.error<Any>(400, """{"error":{"message":"Unknown timezone"}}""".toResponseBody()))
                zone = asked
                TimezoneResponse(asked, "2026-12-14")
            }
            "me" -> me(zone)
            else -> error("unexpected call ${m.name}")
        }
    } as RankZeroApi
}

class PlayerRepositoryTest {
    private val server = ZoneServer()
    private val dao = FakeDao()
    private val session = SessionManager(
        object : TokenStore {
            override suspend fun readRefreshToken(): String? = null
            override suspend fun writeRefreshToken(token: String?) = Unit
        },
        Proxy.newProxyInstance(AuthRefreshApi::class.java.classLoader, arrayOf(AuthRefreshApi::class.java)) { _, m, _ -> error("unexpected call ${m.name}") } as AuthRefreshApi,
    )
    private val repo = PlayerRepository(server.api, dao, json, session, QuestRepository(server.api, dao, json, gameData, {}, { 0L }, FakeTransaction(dao)), { 0L }, SharedFiles(createTempDirectory("shared").toFile()))

    private suspend fun cache(zone: String?) = dao.upsertSnapshot(SnapshotEntity(meJson = json.encodeToString(MeDto.serializer(), me(zone)), updatedAtMillis = 0L))

    @Test
    fun `after travel the server is told the phone's zone, once`() = runTest {
        cache("Europe/Istanbul")
        assertThat(repo.syncTimezone("America/Los_Angeles")).isTrue()
        assertThat(server.zone).isEqualTo("America/Los_Angeles")
        assertThat(repo.cachedMe()!!.settings!!.timezone).isEqualTo("America/Los_Angeles")
        assertThat(repo.syncTimezone("America/Los_Angeles")).isTrue()
        assertThat(server.sent).containsExactly("America/Los_Angeles")
    }

    @Test
    fun `nothing is sent while the zones agree, or before onboarding has set one`() = runTest {
        cache("Europe/Istanbul")
        assertThat(repo.syncTimezone("Europe/Istanbul")).isTrue()
        cache(null)
        assertThat(repo.syncTimezone("Asia/Tokyo")).isFalse()
        dao.clearSnapshot()
        assertThat(repo.syncTimezone("Asia/Tokyo")).isFalse()
        assertThat(server.sent).isEmpty()
    }

    @Test
    fun `offline it tries again next time, but a zone the server refused is not sent again`() = runTest {
        cache("Europe/Istanbul")
        server.online = false
        assertThat(repo.syncTimezone("Asia/Tokyo")).isFalse()
        server.online = true
        server.refuse = true
        assertThat(repo.syncTimezone("Asia/Tokyo")).isFalse()
        assertThat(repo.syncTimezone("Asia/Tokyo")).isFalse()
        assertThat(server.sent).containsExactly("Asia/Tokyo")
        assertThat(repo.cachedMe()!!.settings!!.timezone).isEqualTo("Europe/Istanbul")
    }
}
