package app.rankzero.android.feature.titles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.Loading
import app.rankzero.android.ui.NoSignal
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleDesc
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class TitlesViewModel @Inject constructor(private val player: PlayerRepository) : ViewModel() {
    private val _titles = MutableStateFlow<List<TitleDto>>(emptyList())
    val titles = _titles.asStateFlow()
    private val _failed = MutableStateFlow(false)
    /** True when the last load failed and nothing is on screen yet. */
    val failed = _failed.asStateFlow()
    val me = player.me.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun load() = viewModelScope.launch {
        _failed.value = false
        player.titles().onSuccess { _titles.value = it }.onFailure { _failed.value = _titles.value.isEmpty() }
    }
    fun equip(id: String?) = viewModelScope.launch { player.equipTitle(id) }
}

private val RARITY = mapOf("common" to RzColors.TextMuted, "rare" to RzColors.Cyan, "epic" to RzColors.Violet, "legendary" to RzColors.RankS)

@Composable
fun TitlesScreen(vm: TitlesViewModel = hiltViewModel()) {
    val titles by vm.titles.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    TitlesContent(titles, me?.profile?.equippedTitleId, failed, onRetry = { vm.load() }, onEquip = { vm.equip(it) })
}

/** Titles drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun TitlesContent(titles: List<TitleDto>, equipped: String?, failed: Boolean, onRetry: () -> Unit, onEquip: (String?) -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SystemLabel(term("titles"))
        when {
            titles.isEmpty() && failed -> NoSignal(onRetry = onRetry)
            titles.isEmpty() -> Loading()
            else -> {
                val unlocked = titles.count { it.unlocked }
                Text(stringResource(R.string.titles_progress, unlocked, titles.size), style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted)
                if (unlocked == 0) Text(stringResource(R.string.titles_none_yet), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            }
        }
        titles.sortedByDescending { it.unlocked }.forEach { t ->
            SystemWindow(emphasis = t.unlocked && t.id == equipped, contentPadding = 14.dp, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(titleName(t.id), style = MaterialTheme.typography.titleMedium, color = if (t.unlocked) RARITY[t.rarity] ?: RzColors.TextPrimary else RzColors.TextFaint)
                        Text(titleDesc(t.id), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
                    }
                    when {
                        !t.unlocked -> Text(stringResource(R.string.titles_locked), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
                        t.id == equipped -> TextButton(onClick = { onEquip(null) }) { Text(stringResource(R.string.titles_equipped)) }
                        else -> TextButton(onClick = { onEquip(t.id) }) { Text(stringResource(R.string.titles_equip)) }
                    }
                }
            }
        }
    }
}
