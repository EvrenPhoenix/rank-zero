package app.rankzero.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.core.data.sync.WorkManagerSyncScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class RankZeroApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var syncScheduler: WorkManagerSyncScheduler
    @Inject lateinit var reminders: ReminderScheduler

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(ReminderScheduler.CHANNEL, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        syncScheduler.schedulePeriodic()
        reminders.rescheduleFromCache()
    }
}
