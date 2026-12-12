package app.rankzero.core.data

import app.cash.turbine.test
import app.rankzero.core.data.database.CachedConfigEntity
import app.rankzero.core.data.database.ConfigDao
import app.rankzero.core.data.network.GameConfigDto
import app.rankzero.core.data.network.GameStringsDto
import app.rankzero.core.data.network.HealthDto
import app.rankzero.core.data.network.LevelCurveDto
import app.rankzero.core.data.network.ProgressionConfigDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.StreakDto
import app.rankzero.core.data.repository.ConfigRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.IOException

class ConfigRepositoryTest {
    private val sample = GameConfigDto(
        progression = ProgressionConfigDto(1, LevelCurveDto(100.0, 1.5, 100), StreakDto(0.75), listOf("F", "E", "D", "C", "B", "A", "S")),
        strings = GameStringsDto(1, mapOf("player" to "Challenger"), mapOf("intro_line_1" to "You have been chosen.")),
    )

    private class FakeDao : ConfigDao {
        val state = MutableStateFlow<CachedConfigEntity?>(null)
        override fun observe(): Flow<CachedConfigEntity?> = state
        override suspend fun upsert(entity: CachedConfigEntity) { state.value = entity }
    }

    /** Only health() and config() matter here; built as a proxy so new API methods don't break the test. */
    private class FakeApi(var result: () -> GameConfigDto) {
        val api: RankZeroApi = java.lang.reflect.Proxy.newProxyInstance(RankZeroApi::class.java.classLoader, arrayOf(RankZeroApi::class.java)) { _, m, _ ->
            when (m.name) {
                "config" -> result()
                "health" -> HealthDto("ok", "rank-zero-api", "test", "ok", "now")
                else -> error("unexpected call ${m.name}")
            }
        } as RankZeroApi
    }

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `refresh writes through to the cache`() = runTest {
        val dao = FakeDao()
        val repo = ConfigRepository(FakeApi { sample }.api, dao, json) { 42L }
        repo.config.test {
            assertThat(awaitItem()).isNull()
            assertThat(repo.refresh().isSuccess).isTrue()
            assertThat(awaitItem()).isEqualTo(sample)
        }
        assertThat(dao.state.value?.fetchedAtMillis).isEqualTo(42L)
    }

    @Test
    fun `failed refresh keeps the cached config (offline)`() = runTest {
        val dao = FakeDao()
        val api = FakeApi { sample }
        val repo = ConfigRepository(api.api, dao, json) { 1L }
        repo.refresh()
        api.result = { throw IOException("no network") }

        assertThat(repo.refresh().isFailure).isTrue()
        repo.config.test { assertThat(awaitItem()).isEqualTo(sample) }
    }
}
