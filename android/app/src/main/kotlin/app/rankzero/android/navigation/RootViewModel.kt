package app.rankzero.android.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.core.data.auth.SessionManager
import app.rankzero.core.data.auth.SessionState
import app.rankzero.core.data.repository.Celebration
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class Destination { LOADING, SIGNED_OUT, OFFLINE_SETUP, ONBOARDING, AWAKENING, MAIN }

@HiltViewModel
class RootViewModel @Inject constructor(
    private val session: SessionManager,
    private val player: PlayerRepository,
    private val quests: QuestRepository,
    reminders: ReminderScheduler,
) : ViewModel() {
    private val loadFailed = MutableStateFlow(false)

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

    val celebration: StateFlow<Celebration?> = quests.nextCelebration.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            session.restore()
            if (session.state.value == SessionState.SIGNED_IN) reload()
            player.cachedMe()?.settings?.let { reminders.schedule(it.reminderTime) }
        }
    }

    fun reload() {
        viewModelScope.launch {
            loadFailed.value = false
            loadFailed.value = player.refreshMe().isFailure && player.cachedMe() == null
        }
    }

    fun dismissCelebration(id: Long) = viewModelScope.launch { quests.dismissCelebration(id) }
    fun equipTitle(id: String) = viewModelScope.launch { player.equipTitle(id) }
}
