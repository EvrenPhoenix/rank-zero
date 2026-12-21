package app.rankzero.core.data.system

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

private val Context.appLockDataStore by preferencesDataStore("app_lock")

enum class AutoLockTimeout(val seconds: Int, val label: String) {
    IMMEDIATE(0, "Immediately"),
    ONE_MINUTE(60, "After 1 minute"),
    FIVE_MINUTES(300, "After 5 minutes"),
    FIFTEEN_MINUTES(900, "After 15 minutes");

    companion object {
        fun fromSeconds(seconds: Int): AutoLockTimeout =
            entries.firstOrNull { it.seconds == seconds } ?: ONE_MINUTE
    }
}

data class AppLockSettings(
    val enabled: Boolean = false,
    val timeout: AutoLockTimeout = AutoLockTimeout.ONE_MINUTE,
)

interface AppLockPreferences {
    val settings: Flow<AppLockSettings>
    suspend fun setEnabled(enabled: Boolean)
    suspend fun setTimeout(timeout: AutoLockTimeout)
    suspend fun clear()
}

/** Local-only preferences for optional biometric app lock (excluded from cloud backup). */
@Singleton
class AppLockStore @Inject constructor(@ApplicationContext private val context: Context) : AppLockPreferences {
    private val keyEnabled = booleanPreferencesKey("biometric_lock_enabled")
    private val keyTimeout = intPreferencesKey("auto_lock_timeout_seconds")

    override val settings: Flow<AppLockSettings> = context.appLockDataStore.data.map { prefs ->
        AppLockSettings(
            enabled = prefs[keyEnabled] ?: false,
            timeout = AutoLockTimeout.fromSeconds(prefs[keyTimeout] ?: AutoLockTimeout.ONE_MINUTE.seconds),
        )
    }

    override suspend fun setEnabled(enabled: Boolean) {
        context.appLockDataStore.edit { it[keyEnabled] = enabled }
    }

    override suspend fun setTimeout(timeout: AutoLockTimeout) {
        context.appLockDataStore.edit { it[keyTimeout] = timeout.seconds }
    }

    override suspend fun clear() {
        context.appLockDataStore.edit { it.clear() }
    }
}

/** In-memory no-op implementation for unit tests. */
object NoOpAppLockPreferences : AppLockPreferences {
    override val settings: Flow<AppLockSettings> = MutableStateFlow(AppLockSettings())
    override suspend fun setEnabled(enabled: Boolean) = Unit
    override suspend fun setTimeout(timeout: AutoLockTimeout) = Unit
    override suspend fun clear() = Unit
}
