package app.rankzero.core.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.data.repository.SyncScheduler
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Pushes the offline outbox and pulls today's/tomorrow's quests. Retries with backoff when offline. */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val session: SessionManager,
    private val quests: QuestRepository,
    private val player: PlayerRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!session.signedIn()) return Result.success()
        val pushed = quests.refresh()
        player.refreshMe()
        return if (pushed.isSuccess) Result.success() else Result.retry()
    }
}

@Singleton
class WorkManagerSyncScheduler @Inject constructor(@ApplicationContext private val context: Context) : SyncScheduler {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    private fun request() = OneTimeWorkRequestBuilder<SyncWorker>()
        .setConstraints(online)
        .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()

    override fun requestSync() {
        // APPEND_OR_REPLACE: never cancel a sync that is already sending (REPLACE did, so on a slow
        // network every tap threw away the request in flight). The appended run picks up new ops.
        WorkManager.getInstance(context).enqueueUniqueWork(SYNC_NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, request())
    }

    /**
     * The app came to the front: a sync waiting out its backoff (the server was down for a while,
     * so the wait may have grown to many minutes) starts again now instead, with the first
     * attempt's short wait. A sync that is sending, or nothing waiting, is left alone.
     */
    suspend fun resumeIfBackedOff() {
        val work = WorkManager.getInstance(context)
        val infos = work.getWorkInfosForUniqueWorkFlow(SYNC_NOW).first()
        if (!backedOff(infos.map { it.state to it.runAttemptCount })) return
        work.enqueueUniqueWork(SYNC_NOW, ExistingWorkPolicy.REPLACE, request())
    }

    /** Background refresh every 6 hours (pre-caches tomorrow's quest for offline use). */
    fun schedulePeriodic() {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).setConstraints(online).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

private const val SYNC_NOW = "sync-now"

/**
 * True when the "sync-now" chain ([state] and run attempts of each request) has a sync waiting to
 * try again after a failure and none sending: restarting it then loses nothing, since every run
 * sends the whole outbox. Requests appended behind a waiting one are BLOCKED until it finishes.
 */
internal fun backedOff(chain: List<Pair<WorkInfo.State, Int>>): Boolean =
    chain.none { it.first == WorkInfo.State.RUNNING } &&
        chain.any { (state, attempts) -> state == WorkInfo.State.ENQUEUED && attempts > 0 }
