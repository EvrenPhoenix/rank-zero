package app.rankzero.core.data

import app.rankzero.core.data.database.CelebrationEntity
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.QuestEntity
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.WriteTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.File

/* Shared by the repository tests: the game config from shared/, the app's Json and an in-memory GameDao. */

internal val shared = File(System.getProperty("rankzero.sharedDir") ?: error("rankzero.sharedDir not set"))
internal val gameData = GameData { File(shared, "game-config/$it").readText() }
internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

/** In-memory GameDao. */
internal class FakeDao : GameDao {
    val quests = MutableStateFlow<Map<String, QuestEntity>>(emptyMap())
    val ops = MutableStateFlow<List<PendingOpEntity>>(emptyList())
    val snapshot = MutableStateFlow<SnapshotEntity?>(null)
    val celebrations = MutableStateFlow<List<CelebrationEntity>>(emptyList())
    override fun observeQuest(date: String): Flow<QuestEntity?> = quests.map { it[date] }
    override suspend fun quest(date: String) = quests.value[date]
    override suspend fun questsBefore(date: String) = quests.value.values.filter { it.date < date }.sortedByDescending { it.date }
    override suspend fun upsertQuest(q: QuestEntity) { quests.value = quests.value + (q.date to q) }
    override suspend fun pendingOps() = ops.value
    override fun observePendingCount(): Flow<Int> = ops.map { it.size }
    override suspend fun addOp(op: PendingOpEntity) { ops.value = ops.value.filterNot { it.opId == op.opId } + op } // upsert, like Room
    override suspend fun deleteOps(ids: List<String>) { ops.value = ops.value.filterNot { it.opId in ids } }
    override fun observeSnapshot(): Flow<SnapshotEntity?> = snapshot
    override suspend fun snapshot() = snapshot.value
    override suspend fun upsertSnapshot(s: SnapshotEntity) { snapshot.value = s }
    override fun observeNextCelebration(): Flow<CelebrationEntity?> = celebrations.map { it.firstOrNull() }
    /** Makes the next celebration write fail, as a full disk would. */
    var failCelebrations = false
    override suspend fun addCelebration(c: CelebrationEntity) {
        check(!failCelebrations) { "disk full" }
        celebrations.value = celebrations.value + c.copy(id = celebrations.value.size + 1L)
    }
    override suspend fun deleteCelebration(id: Long) { celebrations.value = celebrations.value.filterNot { it.id == id } }
    override suspend fun clearQuests() { quests.value = emptyMap() }
    override suspend fun clearOps() { ops.value = emptyList() }
    override suspend fun clearSnapshot() { snapshot.value = null }
    override suspend fun clearCelebrations() { celebrations.value = emptyList() }
}

/** Room's transaction for a [FakeDao]: the block's writes all land, or none if it throws. */
internal class FakeTransaction(private val dao: FakeDao) : WriteTransaction {
    override suspend fun write(block: suspend () -> Unit) {
        val quests = dao.quests.value
        val ops = dao.ops.value
        val snapshot = dao.snapshot.value
        val celebrations = dao.celebrations.value
        try {
            block()
        } catch (e: Throwable) {
            dao.quests.value = quests
            dao.ops.value = ops
            dao.snapshot.value = snapshot
            dao.celebrations.value = celebrations
            throw e
        }
    }
}
