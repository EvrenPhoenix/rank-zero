package app.rankzero.android.feature.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.amountText
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.ExerciseFigure
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemStatus
import app.rankzero.core.designsystem.component.SystemText
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class TodayUi(val date: String, val quest: QuestDto? = null, val me: MeDto? = null, val offline: Boolean = false, val pending: Int = 0)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(private val quests: QuestRepository, private val player: PlayerRepository) : ViewModel() {
    private val date = MutableStateFlow(LocalDate.now().toString())
    private val offline = MutableStateFlow(false)

    val ui: StateFlow<TodayUi> = combine(date.flatMapLatest { quests.observeQuest(it) }, player.me, offline, quests.pendingCount, date) { q, me, off, pending, d ->
        TodayUi(d, q, me, off, pending)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi(LocalDate.now().toString()))

    /** Called on open: new day? -> pull from the server; offline -> build today's quest on the phone. */
    fun refresh() = viewModelScope.launch {
        date.value = LocalDate.now().toString()
        val ok = quests.refresh().isSuccess
        offline.value = !ok
        if (!ok) quests.ensureLocalQuest(date.value, player.cachedMe())
        if (ok) player.refreshMe()
    }
}

@Composable
fun TodayScreen(onOpenExercise: (String, Int) -> Unit, onCheckin: (String) -> Unit, vm: TodayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    val q = ui.quest
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SystemLabel(term("daily_quest"), Modifier.weight(1f))
            ui.me?.status?.let { Text(stringResource(R.string.status_streak, it.streak), style = MaterialTheme.typography.labelMedium, color = RzColors.Warning) }
        }
        when {
            ui.offline -> SystemStatus(systemLine("hud_offline"), RzColors.Warning, pulsing = false)
            ui.pending > 0 -> SystemStatus(systemLine("hud_syncing") + " · ${ui.pending}", RzColors.Cyan, pulsing = true)
            else -> SystemStatus(systemLine("hud_online"), RzColors.Success, pulsing = false)
        }
        if (q == null) {
            Text(stringResource(R.string.syncing), color = RzColors.TextMuted)
            return@Column
        }
        SystemWindow(label = term("system"), code = q.date) {
            SystemText(systemLine(q.messageKey), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
            if (q.source == "ai") TunedMark()
            if (q.exercises.isNotEmpty()) {
                EnergyBar(q.completion / 100f)
                Text(
                    if (q.completion >= 100) stringResource(R.string.today_complete) else stringResource(R.string.today_progress, q.completion),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (q.completion >= 100) RzColors.Success else RzColors.TextMuted,
                )
            } else {
                Text(stringResource(R.string.today_rest_body), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            }
        }
        q.exercises.forEach { e -> ExerciseCard(e) { onOpenExercise(q.date, e.position) } }
        GlowButton(stringResource(R.string.today_checkin), onClick = { onCheckin(q.date) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun ExerciseCard(e: QuestExerciseDto, onClick: () -> Unit) {
    SystemWindow(animatedEdge = !e.finalized, modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick), contentPadding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ExerciseFigure(e.exerciseId, exerciseName(e.exerciseId), Modifier.size(64.dp), animate = false)
            Column(Modifier.weight(1f)) {
                Text(exerciseName(e.exerciseId), style = MaterialTheme.typography.titleMedium, color = RzColors.TextPrimary)
                if (e.adapted) TunedMark()
                Text(
                    stringResource(R.string.exercise_sets, e.amounts.size, amountText(e.amounts.first(), e.unit, e.perSide)) +
                        if (e.amounts.distinct().size > 1) " (" + e.amounts.joinToString(" · ") + ")" else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = RzColors.TextMuted,
                )
                val doneSets = e.done.count { it != null }
                if (!e.finalized && doneSets > 0) Text("$doneSets / ${e.amounts.size}", style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
            }
            if (e.finalized) RzIconView(RzIcon.CHECK, RzColors.Success, size = 28.dp) else androidx.compose.foundation.layout.Spacer(Modifier.width(28.dp).height(28.dp))
        }
    }
}

/** Small marker for a quest or exercise the System tuned (ADR-0013). */
@Composable
private fun TunedMark() {
    Text(term("system_tuned"), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
}
