package app.rankzero.android.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.rankzero.android.MainActivity
import app.rankzero.android.R
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local reminders (no push server in Phase 1): one-shot work at the next
 * reminder time; it notifies only if today's quest isn't done, then re-arms.
 * A second job at local midnight pre-builds the day's quest for offline use.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val player: PlayerRepository,
) {
    fun schedule(reminderTime: String?) {
        val wm = WorkManager.getInstance(context)
        if (reminderTime == null) {
            wm.cancelUniqueWork(REMINDER)
        } else {
            val (h, m) = reminderTime.split(":").map { it.toInt() }
            val delay = delayUntil(LocalTime.of(h, m))
            wm.enqueueUniqueWork(REMINDER, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build())
        }
        wm.enqueueUniqueWork(MIDNIGHT, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<MidnightWorker>().setInitialDelay(delayUntil(LocalTime.of(0, 1)), TimeUnit.MILLISECONDS).build())
    }

    fun rescheduleFromCache() {
        CoroutineScope(Dispatchers.IO).launch { player.cachedMe()?.settings?.let { schedule(it.reminderTime) } }
    }

    private fun delayUntil(t: LocalTime): Long {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(t)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next).toMillis()
    }

    companion object {
        const val CHANNEL = "reminders"
        const val REMINDER = "daily-reminder"
        const val MIDNIGHT = "midnight-rollover"
    }
}

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val quests: QuestRepository,
    private val player: PlayerRepository,
    private val scheduler: ReminderScheduler,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val today = LocalDate.now().toString()
        val q = quests.quest(today)
        val done = q != null && (q.kind == "rest" || q.completion >= 75)
        val allowed = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!done && allowed) {
            val tap = PendingIntent.getActivity(
                applicationContext, 0,
                Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(applicationContext, ReminderScheduler.CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(applicationContext.getString(R.string.notif_title))
                .setContentText(applicationContext.getString(R.string.notif_body))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(applicationContext).notify(1, n)
        }
        scheduler.schedule(player.cachedMe()?.settings?.reminderTime)
        return Result.success()
    }
}

@HiltWorker
class MidnightWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val quests: QuestRepository,
    private val player: PlayerRepository,
    private val scheduler: ReminderScheduler,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (quests.refresh().isFailure) quests.ensureLocalQuest(LocalDate.now().toString(), player.cachedMe())
        scheduler.schedule(player.cachedMe()?.settings?.reminderTime)
        return Result.success()
    }
}
