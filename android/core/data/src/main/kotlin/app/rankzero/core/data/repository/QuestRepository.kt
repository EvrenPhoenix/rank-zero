package app.rankzero.core.data.repository

import app.rankzero.core.data.database.CelebrationEntity
import app.rankzero.core.data.database.GameDao
import app.rankzero.core.data.database.PendingOpEntity
import app.rankzero.core.data.database.QuestEntity
import app.rankzero.core.data.database.SnapshotEntity
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.QuestCheckinDto
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.network.RankZeroApi
import app.rankzero.core.data.network.SyncOpDto
import app.rankzero.core.data.network.SyncRequest
import app.rankzero.core.data.network.TrackProgressDto
import app.rankzero.core.domain.game.DayRecord
import app.rankzero.core.domain.game.GenerateInput
import app.rankzero.core.domain.game.Limitation
import app.rankzero.core.domain.game.QuestKind
import app.rankzero.core.domain.game.Rating
import app.rankzero.core.domain.game.SessionResult
import app.rankzero.core.domain.game.Track
import app.rankzero.core.domain.game.TrackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Something to celebrate on screen, from a sync response. */
data class Celebration(val id: Long, val type: String, val data: JsonObject)

/** Requests a background sync (WorkManager in production, a fake in tests). */
fun interface SyncScheduler {
    fun requestSync()
}

/**
 * Runs [write]'s block as one Room transaction: its writes all land or none do (an app stopped
 * halfway leaves nothing half-stored), other writers wait for it, and observers hear once.
 */
fun interface WriteTransaction {
    suspend fun write(block: suspend () -> Unit)
}

/**
 * Offline-first quests. Every action updates the local quest at once and goes
 * into the outbox; [sync] replays the outbox to the server (source of truth)
 * and re-applies anything still pending on top of the server's answer.
 */
@Singleton
class QuestRepository @Inject constructor(
    private val api: RankZeroApi,
    private val dao: GameDao,
    private val json: Json,
    private val gameData: GameData,
    private val scheduler: SyncScheduler,
    private val clock: Clock,
    private val tx: WriteTransaction,
) {
    private val syncMutex = Mutex()

    fun observeQuest(date: String): Flow<QuestDto?> = dao.observeQuest(date).map { it?.let(::decode) }
    val pendingCount: Flow<Int> = dao.observePendingCount()
    val nextCelebration: Flow<Celebration?> = dao.observeNextCelebration().map { e ->
        e?.let {
            runCatching {
                val obj = json.decodeFromString(JsonObject.serializer(), it.json)
                Celebration(it.id, obj["type"]?.jsonPrimitive?.contentOrNull ?: "", obj)
            }.getOrNull()
        }
    }

    suspend fun dismissCelebration(id: Long) = dao.deleteCelebration(id)

    private fun decode(e: QuestEntity): QuestDto? = runCatching { json.decodeFromString(QuestDto.serializer(), e.json) }.getOrNull()
    private fun decodeOp(e: PendingOpEntity): SyncOpDto? = runCatching { json.decodeFromString(SyncOpDto.serializer(), e.json) }.getOrNull()
    private suspend fun store(q: QuestDto, local: Boolean) =
        dao.upsertQuest(QuestEntity(q.date, json.encodeToString(QuestDto.serializer(), q), local, clock.nowMillis()))

    suspend fun quest(date: String): QuestDto? = dao.quest(date)?.let(::decode)

    /** Pull today's + tomorrow's quests (after pushing pending actions first). */
    suspend fun refresh(): Result<Unit> = runCatchingIo {
        sync().getOrThrow()
        val r = api.quests()
        tx.write { r.quests.forEach { store(replayPending(it), local = false) } }
    }

    /**
     * Offline and no quest cached for [today]: build one on the phone with the
     * same engine as the server (safety rules included).
     */
    suspend fun ensureLocalQuest(today: String, me: MeDto?) = tx.write {
        if (dao.quest(today) != null) return@write
        buildLocal(today, me)?.let { store(replayPending(it), local = true) }
    }

    /**
     * The quest the engine builds on the phone for [date], or null without the player's settings
     * and tracks. Pain is the day's latest check-in answer and counts towards the days with pain
     * in the last 7 (3 or more ask the Challenger to see a professional), as on the server.
     */
    private suspend fun buildLocal(date: String, me: MeDto?): QuestDto? {
        val settings = me?.settings ?: return null
        val status = me.status ?: return null
        val startDate = settings.startDate ?: return null
        val limitations = settings.limitations.mapNotNull(::limitationOf)
        val before = dao.questsBefore(date).mapNotNull(::decode)
        val ops = dao.pendingOps().mapNotNull(::decodeOp)
        val pain = ops.lastOrNull { it.type == "checkin" && it.date == date }?.pain
            ?: (quest(date)?.checkin?.pain == true)
        val weekStart = LocalDate.parse(date).minusDays(7).toString()
        val painBefore = before.count { it.date > weekStart && it.checkin?.pain == true }
        val q = gameData.engine.generateQuest(
            GenerateInput(
                date = date,
                startDate = startDate,
                trainingDays = settings.trainingDays,
                limitations = limitations,
                tracks = tracksFor(date, status.tracks, ops, limitations),
                history = before.mapNotNull { it.toDayRecord() },
                painToday = pain,
                painDaysLast7 = painBefore + if (pain) 1 else 0,
            ),
        )
        return QuestDto(
            id = "local-$date",
            date = date,
            kind = q.kind.name.lowercase(),
            dayType = q.dayType.name.lowercase(),
            messageKey = q.messageKey,
            completion = 0,
            exercises = q.exercises.mapIndexed { i, e ->
                QuestExerciseDto(i, e.track, e.exerciseId, e.stage, e.unit.name.lowercase(), e.perSide, e.amounts, e.restS, e.amounts.map { null }, null, false)
            },
            source = "rules_local",
        )
    }

    /**
     * The tracks the server will hold when it builds [date]: its last word, moved on by every
     * exercise finished on the phone since on an earlier day, in order, as the server will when
     * the outbox arrives. Several days trained offline then get the same quests on both sides.
     */
    private suspend fun tracksFor(date: String, server: List<TrackProgressDto>, ops: List<SyncOpDto>, limitations: List<Limitation>): List<TrackState> {
        // A track or kind a newer server added is left out: this version's engine can't move it.
        val tracks = server.mapNotNull { s -> Track.of(s.track)?.let { TrackState(it, s.stage, s.amounts, s.hits, s.hardStreak) } }.toMutableList()
        val finished = mutableSetOf<Pair<String, Int?>>()
        for (op in ops) {
            if (op.type != "exercise_rated" || op.date >= date || !finished.add(op.date to op.position)) continue
            val rating = op.rating?.let { name -> Rating.entries.firstOrNull { r -> r.name.equals(name, ignoreCase = true) } } ?: continue
            val q = quest(op.date) ?: continue
            val e = q.exercises.firstOrNull { it.position == op.position } ?: continue
            val i = tracks.indexOfFirst { it.track.key == e.track }
            if (i < 0) continue // gentle mobility moves no track
            // On a stage a newer server added past this version's ladder the engine can't move the
            // track: keep the server's word (the quest then uses the last stage this version knows).
            if (gameData.config.stageOrNull(tracks[i].track, tracks[i].stage) == null) continue
            val kind = QuestKind.of(q.kind) ?: continue
            val session = SessionResult(kind, e.stage, e.amounts, e.done.map { it ?: 0 }, rating, e.adapted)
            tracks[i] = gameData.engine.applySession(tracks[i], session, limitations).state
        }
        return tracks
    }

    // ------------------------------------------------------------ actions (optimistic + outbox)
    suspend fun completeSet(date: String, position: Int, setIndex: Int, amount: Int) =
        act(SyncOpDto(newOpId(), "set_done", date, questId = serverQuestId(date), position = position, setIndex = setIndex, amount = amount))

    /** Finishes an exercise. Returns the XP the player can expect (the server confirms on sync). */
    suspend fun rate(date: String, position: Int, rating: String, streak: Int): Int {
        act(SyncOpDto(newOpId(), "exercise_rated", date, questId = serverQuestId(date), position = position, rating = rating, at = clock.nowMillis()))
        val q = quest(date) ?: return 0
        val e = q.exercises.firstOrNull { it.position == position } ?: return 0
        val pct = gameData.engine.exerciseCompletion(e.amounts, e.done.map { it ?: 0 })
        return gameData.engine.exerciseXp(e.stage, pct, streak)
    }

    /**
     * Saves the day's check-in. Pain changes the day, as on the server: a quest nobody has started
     * turns into gentle mobility at once (and back when the answer changes), offline too, so the
     * phone never shows training after pain and its sets match the quest the server builds.
     */
    suspend fun checkin(date: String, energy: Int?, soreness: Int?, sleep: Int?, pain: Boolean, painArea: String?, me: MeDto?) {
        val op = SyncOpDto(newOpId(), "checkin", date, energy = energy, soreness = soreness, sleep = sleep, pain = pain, painArea = painArea?.takeIf { pain })
        tx.write {
            actLocally(op)
            val q = quest(date) ?: return@write
            if (q.started() || (q.kind == "mobility") == pain) return@write
            buildLocal(date, me)?.let { store(replayPending(it), local = true) }
        }
        scheduler.requestSync()
    }

    private fun QuestDto.started() = exercises.any { e -> e.finalized || e.done.any { it != null } }

    /** The id of the server's quest for [date], if that's what the phone shows (not one it built itself). */
    private suspend fun serverQuestId(date: String) = quest(date)?.id?.takeUnless { it.startsWith("local-") }

    /**
     * An action goes into the outbox and onto the quest together. A sync storing its answer meanwhile
     * waits, or is waited for: it never puts back the quest as it was before this action.
     */
    private suspend fun act(op: SyncOpDto) {
        tx.write { actLocally(op) }
        scheduler.requestSync() // after the write: a sync starting now sees this action
    }

    private suspend fun actLocally(op: SyncOpDto) {
        dao.addOp(PendingOpEntity(op.opId, json.encodeToString(SyncOpDto.serializer(), op), clock.nowMillis()))
        quest(op.date)?.let { store(applyLocally(it, op), local = dao.quest(op.date)?.local ?: false) }
    }

    private fun applyLocally(q: QuestDto, op: SyncOpDto): QuestDto = when (op.type) {
        "set_done" -> q.copy(exercises = q.exercises.map { e ->
            if (e.position != op.position || e.finalized || op.setIndex == null || op.setIndex < 0 || op.setIndex >= e.done.size) e
            else e.copy(done = e.done.toMutableList().also { it[op.setIndex] = op.amount })
        })
        "exercise_rated" -> {
            val ex = q.exercises.map { e -> if (e.position == op.position) e.copy(finalized = true, rating = op.rating, done = e.done.map { it ?: 0 }) else e }
            val engine = gameData.engine
            val pct = if (ex.isEmpty()) 100 else ex.sumOf { engine.exerciseCompletion(it.amounts, it.done.map { d -> d ?: 0 }) } / ex.size
            q.copy(exercises = ex, completion = pct)
        }
        "checkin" -> q.copy(checkedIn = true, checkin = QuestCheckinDto(op.energy, op.soreness, op.sleep, op.pain == true, op.painArea))
        else -> q
    }

    private suspend fun replayPending(q: QuestDto): QuestDto =
        dao.pendingOps().mapNotNull(::decodeOp).filter { it.date == q.date }.fold(q, ::applyLocally)

    // ------------------------------------------------------------ sync
    suspend fun sync(): Result<Unit> = syncMutex.withLock {
        runCatchingIo {
            while (true) {
                val batch = dao.pendingOps()
                if (batch.isEmpty()) break
                val valid = mutableListOf<SyncOpDto>()
                val corrupt = mutableListOf<String>()
                for (row in batch) {
                    val decoded = decodeOp(row)
                    if (decoded != null) valid += decoded else corrupt += row.opId
                }
                if (valid.isEmpty()) {
                    dao.deleteOps(corrupt)
                    continue
                }
                val r = api.sync(SyncRequest(valid))
                // The answer is stored in one go: stopped halfway, the actions stay in the outbox (the
                // server answers them again, celebrations included) instead of being dropped unseen.
                tx.write {
                    dao.deleteOps(corrupt + r.applied + r.skipped.map { it.opId })
                    r.quests.forEach { store(replayPending(it), local = false) }
                    r.status?.let { status ->
                        dao.snapshot()?.let { s ->
                            runCatching { json.decodeFromString(MeDto.serializer(), s.meJson) }.getOrNull()?.let { existing ->
                                val me = existing.copy(status = status)
                                dao.upsertSnapshot(SnapshotEntity(meJson = json.encodeToString(MeDto.serializer(), me), updatedAtMillis = clock.nowMillis()))
                            }
                        }
                    }
                    r.events.filter { (it["type"]?.jsonPrimitive?.contentOrNull) in CELEBRATED }.forEach {
                        dao.addCelebration(CelebrationEntity(json = json.encodeToString(JsonObject.serializer(), it), createdAtMillis = clock.nowMillis()))
                    }
                }
                if (r.applied.isEmpty() && r.skipped.isEmpty()) break // nothing accepted: avoid a tight loop
            }
        }
    }

    suspend fun clearAll() = tx.write {
        dao.clearQuests(); dao.clearOps(); dao.clearCelebrations()
    }

    /** Null for a quest of a kind a newer server added, which this version's engine can't weigh. */
    private fun QuestDto.toDayRecord(): DayRecord? {
        val questKind = QuestKind.of(kind) ?: return null
        val volume = mutableMapOf<String, Int>()
        exercises.filter { it.track != "mobility" }.forEach { e ->
            volume[e.track] = (volume[e.track] ?: 0) + e.done.sumOf { it ?: 0 } * (gameData.config.rules.progression.stageWeightQuarters + e.stage)
        }
        return DayRecord(date, questKind, completion, volume)
    }

    private companion object {
        val CELEBRATED = setOf("rank_up", "stage_up", "title_unlocked", "level_up")
        fun newOpId() = UUID.randomUUID().toString()
        fun limitationOf(s: String) = Limitation.entries.firstOrNull { it.name.equals(s, ignoreCase = true) }
    }
}

/** Runs network work, keeping cancellation intact. */
suspend fun <T> runCatchingIo(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
