package app.rankzero.core.data.repository

import app.rankzero.core.data.network.RankZeroApi
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ServerStatus {
    data class Online(val env: String) : ServerStatus
    data object Offline : ServerStatus
}

@Singleton
class ServerStatusRepository @Inject constructor(private val api: RankZeroApi) {
    suspend fun check(): ServerStatus = try {
        val h = api.health()
        if (h.status == "ok") ServerStatus.Online(h.env) else ServerStatus.Offline
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        ServerStatus.Offline
    }
}
