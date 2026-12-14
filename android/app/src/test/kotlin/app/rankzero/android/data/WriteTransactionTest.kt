package app.rankzero.android.data

import androidx.room.Room
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.QuestEntity
import app.rankzero.core.data.database.RankZeroDatabase
import app.rankzero.core.data.di.DataModule
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The app's real Room transaction (`DataModule.writeTransaction`), which `QuestRepository` stores a
 * sync's answer and each action with: all of the block's writes land, or none.
 */
@RunWith(RobolectricTestRunner::class)
class WriteTransactionTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), RankZeroDatabase::class.java).build()
    private val dao = db.gameDao()
    private val tx = DataModule.writeTransaction(db)

    @After fun close() = db.close()

    private fun op(id: String) = PendingOpEntity(id, "{}", 0)

    @Test
    fun `a block stopped halfway stores nothing`() = runTest {
        dao.addOp(op("sent"))
        val stopped = runCatching {
            tx.write {
                dao.deleteOps(listOf("sent"))
                dao.upsertQuest(QuestEntity("2026-12-14", "{}", false, 0))
                error("stopped")
            }
        }
        assertThat(stopped.isFailure).isTrue()
        assertThat(dao.pendingOps().map { it.opId }).containsExactly("sent")
        assertThat(dao.quest("2026-12-14")).isNull()
    }

    @Test
    fun `a block that finishes stores everything, a write inside another included`() = runTest {
        tx.write {
            dao.addOp(op("a"))
            tx.write { dao.addOp(op("b")) }
            dao.upsertQuest(QuestEntity("2026-12-14", "{}", false, 0))
        }
        assertThat(dao.pendingOps().map { it.opId }).containsExactly("a", "b")
        assertThat(dao.quest("2026-12-14")).isNotNull()
    }
}
