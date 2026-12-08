package app.rankzero.core.data.database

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

@Database(entities = [CachedConfigEntity::class], version = 1, exportSchema = true)
abstract class RankZeroDatabase : RoomDatabase() {
    abstract fun configDao(): ConfigDao
}
