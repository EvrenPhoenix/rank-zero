package app.rankzero.android.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rankzero.core.data.repository.ConfigRepository
import app.rankzero.core.data.repository.ServerStatus
import app.rankzero.core.data.repository.ServerStatusRepository
import app.rankzero.core.domain.progression.LevelCurve
import app.rankzero.core.domain.progression.LevelProgress
import app.rankzero.core.domain.progression.Leveling
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val server: ServerStatus? = null, // null = checking
    val configVersion: Int? = null, // null = using built-in defaults
    val progress: LevelProgress = Leveling.levelForTotalXp(0, LevelCurve.DEFAULT),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    configRepository: ConfigRepository,
    private val serverStatusRepository: ServerStatusRepository,
) : ViewModel() {
    private val server = MutableStateFlow<ServerStatus?>(null)

    /** Phase 0 preview: a fresh Challenger with 0 XP, using the server's curve when we have it. */
    val state: StateFlow<HomeUiState> = combine(configRepository.config, server) { config, status ->
        val curve = config?.progression?.levelCurve?.toDomain() ?: LevelCurve.DEFAULT
        HomeUiState(
            server = status,
            configVersion = config?.progression?.version,
            progress = Leveling.levelForTotalXp(0, curve),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        viewModelScope.launch {
            server.value = serverStatusRepository.check()
            configRepository.refresh()
        }
    }
}
