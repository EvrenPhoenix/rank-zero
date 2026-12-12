package app.rankzero.core.data

import app.rankzero.core.data.database.CelebrationEntity
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.QuestEntity
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.QuestCheckinDto
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.network.QuestsDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.SettingsDto
import app.rankzero.core.data.network.StatsDto
import app.rankzero.core.data.network.StatusDto
import app.rankzero.core.data.network.SyncOpDto
import app.rankzero.core.data.network.SyncRequest
import app.rankzero.core.data.network.SyncResponseDto
import app.rankzero.core.data.network.TrackProgressDto
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.QuestRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Test
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy

private val shared = File(System.getProperty("rankzero.sharedDir") ?: error("rankzero.sharedDir not set"))
private val gameData = GameData { File(shared, "game-config/$it").readText() }
private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

/** In-memory GameDao. */
private class FakeDao : GameDao {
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
    override suspend fun addCelebration(c: CelebrationEntity) { celebrations.value = celebrations.value + c.copy(id = celebrations.value.size + 1L) }
    override suspend fun deleteCelebration(id: Long) { celebrations.value = celebrations.value.filterNot { it.id == id } }
    override suspend fun clearQuests() { quests.value = emptyMap() }
    override suspend fun clearOps() { ops.value = emptyList() }
    override suspend fun clearSnapshot() { snapshot.value = null }
    override suspend fun clearCelebrations() { celebrations.value = emptyList() }
}

/** Only quests() and sync() are used by QuestRepository; everything else fails loudly. */
private class FakeApi {
    var online = true
    val received = mutableListOf<SyncRequest>()
    var syncResponse: (SyncRequest) -> SyncResponseDto = { req -> SyncResponseDto(req.ops.map { it.opId }, emptyList(), emptyList(), emptyList()) }
    val api: RankZeroApi = Proxy.newProxyInstance(RankZeroApi::class.java.classLoader, arrayOf(RankZeroApi::class.java)) { _, m, args ->
        if (!online) throw IOException("offline")
        when (m.name) {
            "sync" -> (args[0] as SyncRequest).also { received += it }.let(syncResponse)
            "quests" -> QuestsDto("2026-12-07", emptyList())
            else -> error("unexpected call ${m.name}")
        }
    } as RankZeroApi
}

private fun quest(date: String = "2026-12-07") = QuestDto(
    id = "q1", date = date, kind = "normal", dayType = "training", messageKey = "quest_normal", completion = 0,
    exercises = listOf(QuestExerciseDto(0, "push", "wall_pushup", 0, "reps", false, listOf(5, 5), 60, listOf(null, null), null, false)),
)

class QuestRepositoryTest {
    private val dao = FakeDao()
    private val fake = FakeApi()
    private var syncRequests = 0
    private val repo = QuestRepository(fake.api, dao, json, gameData, { syncRequests++ }, { 1_000L })

    private suspend fun seed(q: QuestDto) = dao.upsertQuest(QuestEntity(q.date, json.encodeToString(QuestDto.serializer(), q), false, 0))

    @Test
    fun `completing a set offline updates the quest at once and queues the action`() = runTest {
        seed(quest())
        fake.online = false
        repo.completeSet("2026-12-07", 0, 0, 5)
        assertThat(repo.quest("2026-12-07")!!.exercises[0].done).containsExactly(5, null).inOrder()
        assertThat(dao.ops.value).hasSize(1)
        assertThat(syncRequests).isEqualTo(1)
        assertThat(repo.sync().isFailure).isTrue()
        assertThat(dao.ops.value).hasSize(1) // kept for later
    }

    @Test
    fun `a check-in offline shows as saved at once`() = runTest {
        seed(quest())
        fake.online = false
        assertThat(repo.quest("2026-12-07")!!.checkedIn).isFalse()
        repo.checkin("2026-12-07", energy = 4, soreness = 1, sleep = 2, pain = true, painArea = "knee")
        assertThat(repo.quest("2026-12-07")!!.checkedIn).isTrue()
        // The answers are kept, so "Update" opens with them.
        assertThat(repo.quest("2026-12-07")!!.checkin).isEqualTo(QuestCheckinDto(4, 1, 2, true, "knee"))
        assertThat(dao.ops.value).hasSize(1)
    }

    @Test
    fun `sync sends queued actions in order and clears them`() = runTest {
        seed(quest())
        fake.online = false
        repo.completeSet("2026-12-07", 0, 0, 5)
        repo.completeSet("2026-12-07", 0, 1, 4)
        repo.rate("2026-12-07", 0, "okay", streak = 0)
        fake.online = true
        assertThat(repo.sync().isSuccess).isTrue()
        assertThat(fake.received.single().ops.map { it.type }).containsExactly("set_done", "set_done", "exercise_rated").inOrder()
        assertThat(dao.ops.value).isEmpty()
    }

    @Test
    fun `sync ops leave out unused fields (the server rejects nulls)`() {
        val op = SyncOpDto("op-1", "set_done", "2026-12-07", position = 0, setIndex = 1, amount = 5)
        val encoded = json.encodeToString(SyncOpDto.serializer(), op)
        assertThat(encoded).doesNotContain("null")
        assertThat(encoded).doesNotContain("rating")
    }

    @Test
    fun `rating returns the expected XP and marks the exercise finished locally`() = runTest {
        seed(quest())
        repo.completeSet("2026-12-07", 0, 0, 5)
        repo.completeSet("2026-12-07", 0, 1, 5)
        assertThat(repo.rate("2026-12-07", 0, "easy", streak = 0)).isEqualTo(20)
        assertThat(repo.quest("2026-12-07")!!.exercises[0].finalized).isTrue()
        assertThat(repo.quest("2026-12-07")!!.completion).isEqualTo(100)
    }

    @Test
    fun `server answers keep actions made during the sync`() = runTest {
        seed(quest())
        repo.completeSet("2026-12-07", 0, 0, 5)
        val pendingDuringSync = SyncOpDto("late-op", "set_done", "2026-12-07", position = 0, setIndex = 1, amount = 3)
        var calls = 0
        fake.syncResponse = { req ->
            calls++
            if (calls == 1) {
                // another action lands while the first request is in flight; the server hasn't seen it yet
                kotlinx.coroutines.runBlocking { dao.addOp(PendingOpEntity("late-op", json.encodeToString(SyncOpDto.serializer(), pendingDuringSync), 2)) }
            }
            val done = if (calls == 1) listOf(5, null) else listOf(5, 3)
            SyncResponseDto(req.ops.map { it.opId }, emptyList(), emptyList(), listOf(quest().copy(exercises = listOf(quest().exercises[0].copy(done = done)))))
        }
        // first round: the server's answer lacks the late action, but it's re-applied on top locally
        val firstAnswer = fake.syncResponse
        fake.syncResponse = { req -> firstAnswer(req).also { if (calls == 1) kotlinx.coroutines.runBlocking { assertThat(dao.ops.value.map { it.opId }).contains("late-op") } } }
        repo.sync()
        assertThat(calls).isEqualTo(2) // the late action was sent in a second round
        assertThat(dao.ops.value).isEmpty()
        assertThat(repo.quest("2026-12-07")!!.exercises[0].done).containsExactly(5, 3).inOrder()
    }

    @Test
    fun `rank-ups and titles from the server become celebrations`() = runTest {
        seed(quest())
        repo.completeSet("2026-12-07", 0, 0, 5)
        fake.syncResponse = { req ->
            SyncResponseDto(
                req.ops.map { it.opId }, emptyList(),
                listOf(
                    buildJsonObject { put("type", JsonPrimitive("xp")); put("amount", JsonPrimitive(20)) },
                    buildJsonObject { put("type", JsonPrimitive("rank_up")); put("from", JsonPrimitive("E")); put("to", JsonPrimitive("D")) },
                ),
                emptyList(),
            )
        }
        repo.sync()
        val next = repo.nextCelebration.first()!!
        assertThat(next.type).isEqualTo("rank_up")
        assertThat(dao.celebrations.value).hasSize(1) // plain XP is not a celebration
    }

    @Test
    fun `offline with nothing cached, the phone builds today's quest with the same engine`() = runTest {
        val me = MeDto(
            userId = "u", awakened = true, today = "2026-12-07",
            settings = SettingsDto(emptyList(), emptyList(), null, listOf(1, 3, 5), listOf(2, 4), null, "UTC", true, startDate = "2026-12-07"),
            status = StatusDto(
                1, 0, 0, 100, "E", StatsDto(1, 1, 1, 1), 0, 0, 2, 0, 0,
                listOf(
                    TrackProgressDto("push", 0, "wall_pushup", listOf(5, 5), 8),
                    TrackProgressDto("legs", 1, "box_squat", listOf(5, 5), 7),
                    TrackProgressDto("core", 0, "dead_bug", listOf(5, 5), 7),
                    TrackProgressDto("cardio", 1, "brisk_walk", listOf(600), 7),
                ),
            ),
        )
        repo.ensureLocalQuest("2026-12-07", me) // a Monday = training day
        val q = repo.quest("2026-12-07")!!
        assertThat(q.kind).isEqualTo("normal")
        assertThat(q.exercises.map { it.exerciseId }).containsExactly("wall_pushup", "box_squat", "dead_bug", "brisk_walk").inOrder()
        assertThat(dao.quests.value.getValue("2026-12-07").local).isTrue()
        assertThat(q.source).isEqualTo("rules_local")
    }

    @Test
    fun `a check-in is stored and queued without touching the network`() = runTest {
        seed(quest())
        fake.online = false // any API call would throw
        repo.checkin("2026-12-07", 2, 4, 3, pain = false, painArea = "knee")
        val op = json.decodeFromString(SyncOpDto.serializer(), dao.ops.value.single().json)
        assertThat(op.type).isEqualTo("checkin")
        assertThat(op.painArea).isNull() // only sent with pain
        assertThat(fake.received).isEmpty()
        assertThat(syncRequests).isEqualTo(1) // background sync asked for, not awaited
    }

    @Test
    fun `an AI-tuned quest from the server keeps its source and adapted flags`() = runTest {
        val body = """{"id":"q1","date":"2026-12-07","kind":"normal","dayType":"training","messageKey":"ai_reason_low_energy",
            "completion":0,"source":"ai","exercises":[{"position":0,"track":"push","exerciseId":"wall_pushup","stage":0,"unit":"reps",
            "perSide":false,"amounts":[4,4],"restS":60,"done":[null,null],"finalized":false,"adapted":true}]}"""
        val q = json.decodeFromString(QuestDto.serializer(), body)
        seed(q)
        val stored = repo.quest("2026-12-07")!!
        assertThat(stored.source).isEqualTo("ai")
        assertThat(stored.exercises[0].adapted).isTrue()
    }

    @Test
    fun `a quest from an older server without the new fields still decodes`() {
        val body = """{"id":"q1","date":"2026-12-07","kind":"normal","dayType":"training","messageKey":"quest_normal",
            "completion":0,"exercises":[{"position":0,"track":"push","exerciseId":"wall_pushup","stage":0,"unit":"reps",
            "perSide":false,"amounts":[5,5],"restS":60,"done":[null,null],"finalized":false}]}"""
        val q = json.decodeFromString(QuestDto.serializer(), body)
        assertThat(q.source).isEqualTo("rules")
        assertThat(q.exercises[0].adapted).isFalse()
    }
}
