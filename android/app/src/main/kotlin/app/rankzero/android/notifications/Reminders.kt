package app.rankzero.android.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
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
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Local reminders (no push server in Phase 1): one-shot work at the next
 * reminder time; it notifies only while today's quest still needs doing for the
 * streak ([shouldRemind]), then re-arms. A second job at local midnight
 * pre-builds the day's quest for offline use.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val player: PlayerRepository,
    private val session: SessionManager,
) {
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun schedule(
        reminderTime: String?,
        reminderMinDelay: Duration = Duration.ZERO,
        midnightMinDelay: Duration = Duration.ZERO,
    ) {
        val wm = WorkManager.getInstance(context)
        val parsed = parseReminderTime(reminderTime)
        if (parsed == null) {
            wm.cancelUniqueWork(REMINDER)
        } else {
            val delay = delayUntil(parsed, ZonedDateTime.now(), reminderMinDelay).toMillis()
            wm.enqueueUniqueWork(REMINDER, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build())
        }
        val midnight = delayUntil(LocalTime.of(0, 1), ZonedDateTime.now(), midnightMinDelay).toMillis()
        wm.enqueueUniqueWork(MIDNIGHT, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<MidnightWorker>().setInitialDelay(midnight, TimeUnit.MILLISECONDS).build())
    }

    /** Cancels both jobs: no Challenger is signed in on this phone any more. */
    fun cancel() {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(REMINDER)
        wm.cancelUniqueWork(MIDNIGHT)
    }

    /** Re-arms both jobs from the saved settings, for the phone's current time zone. */
    suspend fun reschedule(
        reminderMinDelay: Duration = Duration.ZERO,
        midnightMinDelay: Duration = Duration.ZERO,
    ) {
        if (!session.signedIn()) {
            cancel()
            return
        }
        player.cachedMe()?.settings?.let { schedule(it.reminderTime, reminderMinDelay, midnightMinDelay) }
    }

    fun rescheduleFromCache() {
        bgScope.launch {
            try {
                reschedule()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Best-effort at process startup; next sign-in or foreground re-arms.
            }
        }
    }

    companion object {
        const val CHANNEL = "reminders"
        const val REMINDER = "daily-reminder"
        const val MIDNIGHT = "midnight-rollover"

        internal fun parseReminderTime(raw: String?): LocalTime? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.trim().split(":")
            if (parts.size != 2) return null
            val h = parts[0].toIntOrNull() ?: return null
            val m = parts[1].toIntOrNull() ?: return null
            if (h !in 0..23 || m !in 0..59) return null
            return LocalTime.of(h, m)
        }

        /**
         * Whether today's reminder goes out: only while [quest] still needs doing to keep the streak
         * ([streakMinPercent], from the game config). Never on a rest day or a pain day: both keep the
         * streak anyway, and after pain the System has said no training today. With no quest at all
         * (no plan yet) it still reminds.
         */
        internal fun shouldRemind(quest: QuestDto?, streakMinPercent: Int): Boolean =
            quest == null || (quest.kind != "rest" && quest.kind != "mobility" && quest.completion < streakMinPercent)

        /**
         * How long until the clock next shows [time] in [now]'s zone. Real time, so a day with a
         * daylight-saving change is 23 or 25 hours long and the reminder still comes at [time];
         * a time the change skips comes just after it. When a worker has just fired, [minDelay]
         * keeps a slightly early firing from scheduling a second run on the same day.
         */
        internal fun delayUntil(time: LocalTime, now: ZonedDateTime, minDelay: Duration = Duration.ZERO): Duration {
            val today = now.toLocalDate().atTime(time).atZone(now.zone)
            val wait = Duration.between(now, today)
            val next = if (wait > minDelay) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
            return Duration.between(now, next)
        }
    }
}

@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val quests: QuestRepository,
    private val player: PlayerRepository,
    private val gameData: GameData,
    private val scheduler: ReminderScheduler,
    private val session: SessionManager,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Signed out, or the account deleted: nothing to remind of, and nothing to re-arm
        // (signing in arms the jobs again).
        if (!session.signedIn()) return Result.success()
        val today = LocalDate.now().toString()
        // The midnight job builds today's quest. When it couldn't run (the phone was off, or the system
        // held it back), build it now, so a rest or pain day is known as one before anything is sent.
        quests.ensureLocalQuest(today, player.cachedMe())
        val remind = ReminderScheduler.shouldRemind(quests.quest(today), gameData.config.streakMinPercent)
        val allowed = ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (remind && allowed) {
            val tap = PendingIntent.getActivity(
                applicationContext, 0,
                Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(applicationContext, ReminderScheduler.CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(applicationContext.getString(R.string.notif_title))
                .setContentText(applicationContext.getString(R.string.notif_body))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(applicationContext).notify(1, n)
        }
        scheduler.reschedule(reminderMinDelay = Duration.ofMinutes(5))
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
    private val session: SessionManager,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!session.signedIn()) return Result.success()
        // A new day: make sure the server counts the same day as the phone, then have its quest ready
        // (built on the phone when offline, or when the server's day hasn't turned yet).
        player.syncTimezone()
        quests.refresh()
        quests.ensureLocalQuest(LocalDate.now().toString(), player.cachedMe())
        scheduler.reschedule(midnightMinDelay = Duration.ofMinutes(5))
        return Result.success()
    }
}

/**
 * The time zone or the clock changed (travel, a manual change): the jobs were timed for the old
 * clock, so re-arm them for the new one. The system only sends these to the app's own receiver.
 */
class TimeChangeReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun reminders(): ReminderScheduler
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_TIMEZONE_CHANGED && intent.action != Intent.ACTION_TIME_CHANGED) return
        val reminders = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).reminders()
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                reminders.reschedule()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Avoid crashing broadcast receiver process on transient storage failure.
            } finally {
                result.finish()
            }
        }
    }
}
