package app.rankzero.core.data.system

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dayStartStore by preferencesDataStore(name = "day_start")

/**
 * Whether the System should ask "Ready for the new day?": on the first open of each calendar day
 * on the phone, until the Challenger answers Yes.
 *
 * Days are the phone's local dates, checked each time the app comes to the front, so a restart,
 * a reinstall of the process or a new time zone is handled the same way. Only a day *after* the
 * last accepted one asks again: flying west across midnight (the date goes back) never asks twice.
 */
fun needsDayStart(lastAccepted: LocalDate?, today: LocalDate): Boolean = lastAccepted == null || today.isAfter(lastAccepted)

/** The later of two days (either may be missing). */
internal fun laterDay(a: LocalDate?, b: LocalDate?): LocalDate? = when {
    a == null -> b
    b == null -> a
    else -> maxOf(a, b)
}

/** Remembers the last local day the Challenger answered Yes to the System (on this phone only). */
@Singleton
class DayStartStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val key = stringPreferencesKey("accepted_day_v1")

    /** The last accepted day; null before the first Yes. A damaged value counts as none. */
    val acceptedDay: Flow<LocalDate?> = context.dayStartStore.data.map { prefs ->
        prefs[key]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }

    /** Records [day] as accepted; an earlier day never replaces a later one. */
    suspend fun accept(day: LocalDate) {
        context.dayStartStore.edit { prefs ->
            val stored = prefs[key]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            prefs[key] = (laterDay(stored, day) ?: day).toString()
        }
    }
}
