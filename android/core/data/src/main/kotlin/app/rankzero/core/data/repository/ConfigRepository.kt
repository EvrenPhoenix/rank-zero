package app.rankzero.core.data.repository

import app.rankzero.core.data.database.CachedConfigEntity
import app.rankzero.core.data.database.ConfigDao
import app.rankzero.core.data.network.GameConfigDto
import app.rankzero.core.data.network.RankZeroApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-first: the UI observes the Room cache; [refresh] pulls from the
 * server when online and writes through. A failed refresh never clears the cache.
 */
@Singleton
class ConfigRepository @Inject constructor(
    private val api: RankZeroApi,
    private val dao: ConfigDao,
    private val json: Json,
    private val clock: Clock,
) {
    val config: Flow<GameConfigDto?> = dao.observe().map { cached ->
        cached?.let { runCatching { json.decodeFromString(GameConfigDto.serializer(), it.json) }.getOrNull() }
    }

    suspend fun refresh(): Result<Unit> = try {
        val fresh = api.config()
        dao.upsert(CachedConfigEntity(json = json.encodeToString(GameConfigDto.serializer(), fresh), fetchedAtMillis = clock.nowMillis()))
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}

fun interface Clock {
    fun nowMillis(): Long
}
