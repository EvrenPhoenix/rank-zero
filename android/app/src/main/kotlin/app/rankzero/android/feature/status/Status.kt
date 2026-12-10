package app.rankzero.android.feature.status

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
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.designsystem.component.AvatarSigil
import app.rankzero.core.designsystem.component.AvatarSpec
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.StatRow
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StatusViewModel @Inject constructor(private val player: PlayerRepository, val gameData: GameData) : ViewModel() {
    val me = player.me.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun refresh() = viewModelScope.launch { player.refreshMe() }
}

/** The Status window. Stat bars fill toward 100. */
@Composable
fun StatusScreen(vm: StatusViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    val s = me?.status ?: return
    val p = me?.profile
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SystemWindow(label = term("status_window")) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val avatar = vm.gameData.avatars.firstOrNull { it.id == p?.avatarId } ?: vm.gameData.avatars.first()
                AvatarSigil(AvatarSpec(avatar.id, avatar.shape, avatar.palette, avatar.glyph), size = 72.dp)
                Column(Modifier.weight(1f)) {
                    Text(p?.username ?: term("player"), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
                    p?.equippedTitleId?.let { Text(titleName(it), style = MaterialTheme.typography.labelMedium, color = RzColors.Violet) }
                    Text(stringResource(R.string.status_level, s.level), style = MaterialTheme.typography.labelLarge, color = RzColors.Cyan)
                }
                RankBadge(Rank.valueOf(s.rank), size = 64.dp)
            }
            EnergyBar(if (s.xpForNextLevel == 0) 1f else s.xpIntoLevel / s.xpForNextLevel.toFloat())
            Text(stringResource(R.string.status_xp, s.xpIntoLevel, s.xpForNextLevel), style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted)
            StatRow(term("stat_strength"), s.stats.strength, s.stats.strength / 100f)
            StatRow(term("stat_endurance"), s.stats.endurance, s.stats.endurance / 100f)
            StatRow(term("stat_agility"), s.stats.agility, s.stats.agility / 100f)
            StatRow(term("stat_vitality"), s.stats.vitality, s.stats.vitality / 100f)
        }
        SystemWindow(animatedEdge = false) {
            Text(stringResource(R.string.status_streak, s.streak) + " · " + stringResource(R.string.status_best_streak, s.bestStreak), color = RzColors.Warning, style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.status_rest_left, s.restDaysLeftThisWeek), color = RzColors.TextMuted)
            Text(stringResource(R.string.status_quests, s.questsCompleted), color = RzColors.TextMuted)
            Text(stringResource(R.string.status_dungeons, s.dungeonsCleared), color = RzColors.TextMuted)
        }
        SystemWindow(label = stringResource(R.string.status_tracks), animatedEdge = false) {
            s.tracks.forEach { t ->
                Column(Modifier.fillMaxWidth()) {
                    Text("${term("track_${t.track}").uppercase()} · ${exerciseName(t.exerciseId)}", style = MaterialTheme.typography.labelMedium, color = RzColors.TextPrimary)
                    EnergyBar((t.stage + 1) / t.stageCount.toFloat(), segments = t.stageCount)
                }
            }
        }
        s.nextRank?.let { n ->
            SystemWindow(label = stringResource(R.string.status_next_rank, n.rank), animatedEdge = false) {
                Text((if (s.level >= n.minLevel) "✓ " else "· ") + stringResource(R.string.status_need_level, n.minLevel), color = if (s.level >= n.minLevel) RzColors.Success else RzColors.TextMuted)
                if (n.minBestStreak > 0) Text((if (s.bestStreak >= n.minBestStreak) "✓ " else "· ") + stringResource(R.string.status_need_streak, n.minBestStreak), color = if (s.bestStreak >= n.minBestStreak) RzColors.Success else RzColors.TextMuted)
                n.bests.forEach { b ->
                    val ex = vm.gameData.config.stage(app.rankzero.core.domain.game.Track.valueOf(b.track.uppercase()), b.minStage)
                    val amount = if (ex.unit.name == "SECONDS") "${b.minAmount / 60} min" else "${b.minAmount}"
                    Text((if (b.met) "✓ " else "· ") + "${exerciseName(ex.id)}: $amount", color = if (b.met) RzColors.Success else RzColors.TextMuted)
                }
            }
        }
    }
}
