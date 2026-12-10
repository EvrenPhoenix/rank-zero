package app.rankzero.core.data.database

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Last game config we received, so the app works offline from first launch onward. */
@Entity(tableName = "cached_config")
data class CachedConfigEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val json: String,
    val fetchedAtMillis: Long,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Dao
interface ConfigDao {
    @Query("SELECT * FROM cached_config WHERE id = 1")
    fun observe(): Flow<CachedConfigEntity?>

    @Upsert
    suspend fun upsert(entity: CachedConfigEntity)
}

/** One day's quest as JSON (server QuestDto, or a locally generated one when offline). */
@Entity(tableName = "quests")
data class QuestEntity(@PrimaryKey val date: String, val json: String, val local: Boolean, val updatedAtMillis: Long)

/** Outbox: actions done offline, replayed to POST /v1/sync in order (idempotent by opId). */
@Entity(tableName = "pending_ops")
data class PendingOpEntity(@PrimaryKey val opId: String, val json: String, val createdAtMillis: Long)

/** Cached GET /v1/me (profile, settings, status). */
@Entity(tableName = "snapshot")
data class SnapshotEntity(@PrimaryKey val id: Int = 1, val meJson: String, val updatedAtMillis: Long)

/** Rank-ups, stage-ups and titles waiting to be celebrated on screen. */
@Entity(tableName = "celebrations")
data class CelebrationEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val json: String, val createdAtMillis: Long)

@Dao
interface GameDao {
    @Query("SELECT * FROM quests WHERE date = :date") fun observeQuest(date: String): Flow<QuestEntity?>
    @Query("SELECT * FROM quests WHERE date = :date") suspend fun quest(date: String): QuestEntity?
    @Query("SELECT * FROM quests WHERE date < :date ORDER BY date DESC LIMIT 30") suspend fun questsBefore(date: String): List<QuestEntity>
    @Upsert suspend fun upsertQuest(q: QuestEntity)

    @Query("SELECT * FROM pending_ops ORDER BY createdAtMillis, opId LIMIT 200") suspend fun pendingOps(): List<PendingOpEntity>
    @Query("SELECT COUNT(*) FROM pending_ops") fun observePendingCount(): Flow<Int>
    @Upsert suspend fun addOp(op: PendingOpEntity)
    @Query("DELETE FROM pending_ops WHERE opId IN (:ids)") suspend fun deleteOps(ids: List<String>)

    @Query("SELECT * FROM snapshot WHERE id = 1") fun observeSnapshot(): Flow<SnapshotEntity?>
    @Query("SELECT * FROM snapshot WHERE id = 1") suspend fun snapshot(): SnapshotEntity?
    @Upsert suspend fun upsertSnapshot(s: SnapshotEntity)

    @Query("SELECT * FROM celebrations ORDER BY id LIMIT 1") fun observeNextCelebration(): Flow<CelebrationEntity?>
    @Upsert suspend fun addCelebration(c: CelebrationEntity)
    @Query("DELETE FROM celebrations WHERE id = :id") suspend fun deleteCelebration(id: Long)

    @Query("DELETE FROM quests") suspend fun clearQuests()
    @Query("DELETE FROM pending_ops") suspend fun clearOps()
    @Query("DELETE FROM snapshot") suspend fun clearSnapshot()
    @Query("DELETE FROM celebrations") suspend fun clearCelebrations()
}

@Database(
    entities = [CachedConfigEntity::class, QuestEntity::class, PendingOpEntity::class, SnapshotEntity::class, CelebrationEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class RankZeroDatabase : RoomDatabase() {
    abstract fun configDao(): ConfigDao
    abstract fun gameDao(): GameDao
}
