package app.rankzero.android.feature.titles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.Loading
import app.rankzero.android.ui.NoSignal
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleDesc
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.network.TitleProgressDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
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
private val RARITY_LABEL = mapOf(
    "common" to R.string.titles_rarity_common,
    "rare" to R.string.titles_rarity_rare,
    "epic" to R.string.titles_rarity_epic,
    "legendary" to R.string.titles_rarity_legendary,
)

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
        val unlocked = titles.count { it.unlocked }
        ScreenHeader(term("titles"), subtitle = if (titles.isEmpty()) null else stringResource(R.string.titles_progress, unlocked, titles.size))
        when {
            titles.isEmpty() && failed -> NoSignal(onRetry = onRetry)
            titles.isEmpty() -> Loading()
            unlocked == 0 -> Text(stringResource(R.string.titles_none_yet), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
        }
        sortTitles(titles).forEach { t -> TitleRow(t, equipped == t.id, onEquip) }
    }
}

/** Unlocked first, then the locked ones the Challenger is closest to. */
internal fun sortTitles(titles: List<TitleDto>): List<TitleDto> =
    titles.sortedWith(compareByDescending<TitleDto> { it.unlocked }.thenByDescending { it.progress?.fraction() ?: -1f })

private fun TitleProgressDto.fraction() = if (target <= 0) 0f else current.toFloat() / target

@Composable
private fun TitleRow(t: TitleDto, isEquipped: Boolean, onEquip: (String?) -> Unit) {
    val rarity = RARITY[t.rarity] ?: RzColors.TextMuted
    val progress = t.progress
    SystemWindow(emphasis = t.unlocked && isEquipped, contentPadding = 16.dp, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Medallion(rarity, t.unlocked)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    RARITY_LABEL[t.rarity]?.let { stringResource(it).uppercase() }.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = if (t.unlocked) rarity else rarity.copy(alpha = 0.6f),
                )
                Text(
                    titleName(t.id),
                    style = MaterialTheme.typography.titleMedium,
                    color = when {
                        !t.unlocked -> RzColors.TextMuted
                        t.rarity == "common" -> RzColors.TextPrimary
                        else -> rarity
                    },
                )
                Text(titleDesc(t.id), style = MaterialTheme.typography.bodyMedium, color = if (t.unlocked) RzColors.TextMuted else RzColors.TextFaint)
            }
            when {
                isEquipped && t.unlocked -> Pill(stringResource(R.string.titles_equipped), RzColors.Cyan, filled = true) { onEquip(null) }
                t.unlocked -> Pill(stringResource(R.string.titles_equip), RzColors.TextPrimary, filled = false) { onEquip(t.id) }
                progress == null -> Text(stringResource(R.string.titles_locked), style = MaterialTheme.typography.labelMedium, color = RzColors.TextFaint)
            }
        }
        if (!t.unlocked && progress != null) {
            // Starts under the text, not under the medallion.
            Row(Modifier.padding(start = 58.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EnergyBar(progress.fraction(), Modifier.weight(1f), segments = progress.target)
                Text(stringResource(R.string.titles_progress_count, progress.current, progress.target), style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
            }
        }
    }
}

/** A small crest in the title's rarity colour; dim while the title is locked. */
@Composable
private fun Medallion(color: Color, unlocked: Boolean) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .size(44.dp)
            .clip(shape)
            .background(if (unlocked) color.copy(alpha = 0.12f) else RzColors.Track.copy(alpha = 0.5f))
            .border(1.dp, if (unlocked) color.copy(alpha = 0.5f) else RzColors.Line, shape),
        contentAlignment = Alignment.Center,
    ) {
        RzIconView(RzIcon.TITLES, if (unlocked) color else RzColors.TextFaint, size = 22.dp)
    }
}

/** Equip / Equipped: a small pill. Equipped is filled cyan with a tick; tapping it takes the title off. */
@Composable
private fun Pill(text: String, color: Color, filled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .background(if (filled) color.copy(alpha = 0.12f) else Color.Transparent)
            .border(1.dp, color.copy(alpha = if (filled) 0.6f else 0.3f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (filled) RzIconView(RzIcon.CHECK, color, size = 12.dp)
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}
