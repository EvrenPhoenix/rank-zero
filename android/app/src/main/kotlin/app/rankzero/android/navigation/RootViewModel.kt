package app.rankzero.android.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.SessionState
import app.rankzero.core.data.repository.Celebration
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.data.sync.WorkManagerSyncScheduler
import app.rankzero.core.data.system.DayStartStore
import app.rankzero.core.data.system.needsDayStart
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

enum class Destination { LOADING, SIGNED_OUT, OFFLINE_SETUP, ONBOARDING, AWAKENING, MAIN }

@HiltViewModel
class RootViewModel @Inject constructor(
    private val session: SessionManager,
    private val player: PlayerRepository,
    private val quests: QuestRepository,
    private val dayStart: DayStartStore,
    private val reminders: ReminderScheduler,
    private val sync: WorkManagerSyncScheduler,
) : ViewModel() {
    private val loadFailed = MutableStateFlow(false)

    /** The phone's date, read again each time the app comes to the front ([onForeground]). */
    private val today = MutableStateFlow(localToday())

    /** A Yes given in this run, so the prompt goes away at once (the store saves it a moment later). */
    private val acceptedNow = MutableStateFlow<LocalDate?>(null)

    val destination: StateFlow<Destination> = combine(session.state, player.me, loadFailed) { s, me, failed ->
        when {
            s == SessionState.UNKNOWN -> Destination.LOADING
            s == SessionState.SIGNED_OUT -> Destination.SIGNED_OUT
            me == null -> if (failed) Destination.OFFLINE_SETUP else Destination.LOADING
            me.profile == null || me.settings == null -> Destination.ONBOARDING
            !me.awakened -> Destination.AWAKENING
            else -> Destination.MAIN
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Destination.LOADING)

    /**
     * Whether the System asks "Ready for the new day?" over Home: the first time the app comes to
     * the front on each local day, until the answer is Yes. Null until the stored day is read, so
     * Home never flashes before the prompt.
     */
    val askDayStart: StateFlow<Boolean?> = combine(dayStart.acceptedDay, acceptedNow, today) { stored, now, day ->
        needsDayStart(listOfNotNull(stored, now).maxOrNull(), day)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Today's date, for the prompt's corner. */
    val day: StateFlow<LocalDate> = today

    val celebration: StateFlow<Celebration?> = quests.nextCelebration.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            session.restore()
            if (session.state.value == SessionState.SIGNED_IN) reload()
            // At start, reminders are rescheduled from the same cache by RankZeroApplication, off the main thread.
        }
        // Someone who has just finished onboarding or Awakening has started their day: don't ask
        // them "Ready for the new day?" the moment they arrive on Home.
        viewModelScope.launch {
            var previous = Destination.LOADING
            destination.collect { d ->
                if (d == Destination.MAIN && (previous == Destination.ONBOARDING || previous == Destination.AWAKENING)) acceptDay()
                // Reminders exist while a Challenger is signed in: armed on arriving Home from signing in
                // or setting up in this run, cancelled on signing out (or when the session ran out).
                if (d == Destination.MAIN && previous != Destination.LOADING && previous != Destination.MAIN) launch(Dispatchers.IO) { reminders.reschedule() }
                if (d == Destination.SIGNED_OUT) launch(Dispatchers.IO) { reminders.cancel() }
                if (d != Destination.LOADING) previous = d
            }
        }
    }

    /**
     * The app came to the front: a new day may have begun, or the time zone changed (travel). The
     * server is told the phone's zone so both count the same day; it is a no-op when they agree.
     */
    fun onForeground() {
        today.value = localToday()
        if (destination.value != Destination.MAIN) return
        viewModelScope.launch { player.syncTimezone() }
        // Off the main thread: at launch WorkManager may still be starting on the startup thread.
        viewModelScope.launch(Dispatchers.IO) { sync.resumeIfBackedOff() }
    }

    /** Yes to the System, on the first-launch notice or the daily question: today is started. */
    fun acceptDay() {
        val day = today.value
        acceptedNow.value = day
        viewModelScope.launch { dayStart.accept(day) }
    }

    fun reload() {
        viewModelScope.launch {
            loadFailed.value = false
            loadFailed.value = player.refreshMe().isFailure && player.cachedMe() == null
        }
    }

    fun dismissCelebration(id: Long) = viewModelScope.launch { quests.dismissCelebration(id) }
    fun equipTitle(id: String) = viewModelScope.launch { player.equipTitle(id) }

    private fun localToday(): LocalDate = LocalDate.now(ZoneId.systemDefault())
}
