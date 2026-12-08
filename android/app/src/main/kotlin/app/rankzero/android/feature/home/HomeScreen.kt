package app.rankzero.android.feature.home

import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rankzero.android.R
import app.rankzero.core.data.repository.ServerStatus
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.StatRow
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.designsystem.R as DsR

@Composable
fun HomeScreen(onReplayIntro: () -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HomeContent(state, onReplayIntro)
}

/** Phase 0 placeholder: shows the design system and that app <-> server <-> shared logic are wired. */
@Composable
internal fun HomeContent(state: HomeUiState, onReplayIntro: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(RzColors.Void)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SystemLabel(stringResource(R.string.home_preview_label), color = RzColors.Violet)

        SystemWindow(label = stringResource(DsR.string.term_status_window)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RankBadge(Rank.E)
                Column {
                    Text(stringResource(DsR.string.term_player), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
                    Text(
                        stringResource(R.string.home_level_value, state.progress.level),
                        style = MaterialTheme.typography.labelLarge,
                        color = RzColors.Cyan,
                    )
                }
            }
            EnergyBar(state.progress.fraction)
            Text(
                stringResource(R.string.home_xp_value, state.progress.xpIntoLevel, state.progress.xpForNextLevel),
                style = MaterialTheme.typography.labelSmall,
                color = RzColors.TextMuted,
            )
            StatRow(stringResource(DsR.string.term_stat_strength_short), 1, 0.05f)
            StatRow(stringResource(DsR.string.term_stat_endurance_short), 1, 0.05f)
            StatRow(stringResource(DsR.string.term_stat_agility_short), 1, 0.05f)
            StatRow(stringResource(DsR.string.term_stat_vitality_short), 1, 0.05f)
        }

        SystemWindow(animatedEdge = false) {
            val serverText = when (val s = state.server) {
                null -> stringResource(R.string.home_server_checking)
                is ServerStatus.Online -> stringResource(R.string.home_server_online, s.env)
                ServerStatus.Offline -> stringResource(R.string.home_server_offline)
            }
            Text(serverText, style = MaterialTheme.typography.bodyMedium, color = RzColors.TextPrimary)
            Text(
                state.configVersion?.let { stringResource(R.string.home_config_cached, it) }
                    ?: stringResource(R.string.home_config_bundled),
                style = MaterialTheme.typography.bodyMedium,
                color = RzColors.TextMuted,
            )
            Text(stringResource(R.string.home_phase_note), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
        }

        GlowButton(stringResource(R.string.home_replay_intro), onClick = onReplayIntro, modifier = Modifier.fillMaxWidth())
    }
}
