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
import app.rankzero.core.data.system.AppLockPreferences
import app.rankzero.core.data.system.AppLockSettings
import app.rankzero.core.data.system.DayStartStore
import app.rankzero.core.data.system.needsDayStart
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class Destination { LOADING, SIGNED_OUT, RECOVERY_KEY, OFFLINE_SETUP, ONBOARDING, AWAKENING, MAIN }

@HiltViewModel
class RootViewModel @Inject constructor(
    private val session: SessionManager,
    private val player: PlayerRepository,
    private val quests: QuestRepository,
    private val dayStart: DayStartStore,
    private val reminders: ReminderScheduler,
    private val sync: WorkManagerSyncScheduler,
    private val appLockPrefs: AppLockPreferences,
) : ViewModel() {
    private val loadFailed = MutableStateFlow(false)
    private val today = MutableStateFlow(localToday())
    private val acceptedNow = MutableStateFlow<LocalDate?>(null)

    private val _appLockSettings = appLockPrefs.settings.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        AppLockSettings(),
    )
    private var backgroundedAtMs: Long? = null
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    val pendingRecoveryKey: StateFlow<String?> = player.pendingRecoveryKey
    val pendingRecoveryIsOnboarding: StateFlow<Boolean> = player.pendingRecoveryIsOnboarding
    val currentUsername: StateFlow<String?> = combine(player.me) { (me) ->
        me?.username ?: me?.profile?.username
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val destination: StateFlow<Destination> = combine(
        session.state,
        player.pendingRecoveryKey,
        player.me,
        loadFailed,
    ) { s, recoveryKey, me, failed ->
        when {
            recoveryKey != null -> Destination.RECOVERY_KEY
            s == SessionState.UNKNOWN -> Destination.LOADING
            s == SessionState.SIGNED_OUT -> Destination.SIGNED_OUT
            me == null -> if (failed) Destination.OFFLINE_SETUP else Destination.LOADING
            me.profile == null || me.settings == null -> Destination.ONBOARDING
            !me.awakened -> Destination.AWAKENING
            else -> Destination.MAIN
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Destination.LOADING)

    val askDayStart: StateFlow<Boolean?> = combine(dayStart.acceptedDay, acceptedNow, today) { stored, now, day ->
        needsDayStart(listOfNotNull(stored, now).maxOrNull(), day)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val day: StateFlow<LocalDate> = today
    val celebration: StateFlow<Celebration?> = quests.nextCelebration.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            session.restore()
            if (session.state.value == SessionState.SIGNED_IN) {
                if (_appLockSettings.value.enabled) _locked.value = true
                reload()
            }
        }
        viewModelScope.launch {
            var previous = Destination.LOADING
            destination.collect { d ->
                if (d == Destination.MAIN && (previous == Destination.ONBOARDING || previous == Destination.AWAKENING)) acceptDay()
                if (d == Destination.MAIN && previous != Destination.LOADING && previous != Destination.MAIN) launch(Dispatchers.IO) { reminders.reschedule() }
                if (d == Destination.SIGNED_OUT) {
                    _locked.value = false
                    backgroundedAtMs = null
                    launch(Dispatchers.IO) { reminders.cancel() }
                }
                if (d != Destination.LOADING) previous = d
            }
        }
    }

    fun onBackground() {
        backgroundedAtMs = System.currentTimeMillis()
    }

    fun onForeground() {
        today.value = localToday()
        val settings = _appLockSettings.value
        val bg = backgroundedAtMs
        if (settings.enabled && session.state.value == SessionState.SIGNED_IN && bg != null) {
            val elapsedMs = System.currentTimeMillis() - bg
            if (elapsedMs >= settings.timeout.seconds * 1000L) {
                _locked.value = true
            }
        }
        backgroundedAtMs = null
        if (destination.value != Destination.MAIN) return
        viewModelScope.launch { player.syncTimezone() }
        viewModelScope.launch(Dispatchers.IO) { sync.resumeIfBackedOff() }
    }

    fun unlockApp() {
        _locked.value = false
    }

    fun confirmRecoveryKeySaved() {
        viewModelScope.launch {
            player.confirmAndDismissRecoveryKey()
        }
    }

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
