package app.rankzero.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.core.data.sync.WorkManagerSyncScheduler
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlin.concurrent.thread

@HiltAndroidApp
class RankZeroApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    // Lazy: creating these starts WorkManager and builds the database and network stack, which
    // the first frame doesn't need, so it happens on a background thread (see onCreate).
    @Inject lateinit var syncScheduler: Lazy<WorkManagerSyncScheduler>
    @Inject lateinit var reminders: Lazy<ReminderScheduler>

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(ReminderScheduler.CHANNEL, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        // Housekeeping that must happen whenever the process starts (also for a reminder or a
        // sync with no screen), kept off the main thread so it never delays the first frame.
        thread(name = "rz-startup") {
            syncScheduler.get().schedulePeriodic()
            reminders.get().rescheduleFromCache()
        }
    }
}
