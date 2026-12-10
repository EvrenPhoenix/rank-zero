package app.rankzero.android.feature.exercise

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.rankzero.android.ui.exerciseCues
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.designsystem.component.ExerciseFigure
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.Stepper
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.TimerRing
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ExerciseViewModel @Inject constructor(private val quests: QuestRepository, private val player: PlayerRepository) : ViewModel() {
    private var date = ""
    private var position = 0
    private val _xp = MutableStateFlow<Int?>(null)
    val xp = _xp.asStateFlow()
    lateinit var exercise: StateFlow<QuestExerciseDto?>

    fun bind(date: String, position: Int) {
        if (this::exercise.isInitialized) return
        this.date = date
        this.position = position
        exercise = quests.observeQuest(date).map { q -> q?.exercises?.firstOrNull { it.position == position } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    fun setDone(setIndex: Int, amount: Int) = viewModelScope.launch { quests.completeSet(date, position, setIndex, amount) }

    fun rate(rating: String) = viewModelScope.launch {
        val streak = player.cachedMe()?.status?.streak ?: 0
        _xp.value = quests.rate(date, position, rating, streak)
    }
}

@Composable
fun ExerciseScreen(date: String, position: Int, onClose: () -> Unit, vm: ExerciseViewModel = hiltViewModel()) {
    vm.bind(date, position)
    val ex by vm.exercise.collectAsStateWithLifecycle()
    val xp by vm.xp.collectAsStateWithLifecycle()
    val e = ex ?: return
    var restLeft by remember { mutableIntStateOf(0) }
    var timerFor by remember { mutableStateOf<Int?>(null) } // set index whose hold/walk timer is running
    var adjusting by remember { mutableStateOf<Int?>(null) }
    val nextSet = e.done.indexOfFirst { it == null }
    val allSetsDone = nextSet == -1

    LaunchedEffect(restLeft) { if (restLeft > 0) { delay(1000); restLeft-- } }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.clickable(role = Role.Button, onClick = onClose).padding(8.dp)) { RzIconView(RzIcon.BACK, RzColors.TextPrimary) }
            Text(exerciseName(e.exerciseId), style = MaterialTheme.typography.headlineMedium, color = RzColors.TextPrimary)
        }
        ExerciseFigure(e.exerciseId, exerciseName(e.exerciseId), Modifier.fillMaxWidth().height(200.dp))
        if (e.adapted) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(term("system_tuned"), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
                Text(systemLine("adapted_note"), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            }
        }
        SystemWindow(label = stringResource(R.string.ex_how_to), animatedEdge = false) {
            exerciseCues(e.exerciseId).forEachIndexed { i, cue -> Text("${i + 1}. $cue", style = MaterialTheme.typography.bodyMedium, color = RzColors.TextPrimary) }
            Text(systemLine("safety_stop"), style = MaterialTheme.typography.labelSmall, color = RzColors.Warning)
        }

        when {
            restLeft > 0 -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SystemLabel(stringResource(R.string.ex_rest))
                TimerRing(restLeft / e.restS.coerceAtLeast(1).toFloat(), "${restLeft}s")
                TextButton(onClick = { restLeft = 0 }) { Text(stringResource(R.string.action_skip)) }
            }
            timerFor != null -> HoldTimer(seconds = e.amounts[timerFor!!], onFinished = { secs ->
                vm.setDone(timerFor!!, secs); timerFor = null; if (e.restS > 0) restLeft = e.restS
            })
            else -> e.amounts.forEachIndexed { i, amount ->
                val done = e.done.getOrNull(i)
                SetRow(
                    index = i, label = amountText(amount, e.unit, e.perSide), done = done, isNext = i == nextSet && !e.finalized, finalized = e.finalized,
                    onDone = {
                        if (e.unit == "seconds") timerFor = i
                        else { vm.setDone(i, amount); if (i < e.amounts.lastIndex && e.restS > 0) restLeft = e.restS }
                    },
                    onAdjust = { adjusting = i },
                )
            }
        }

        if (allSetsDone && !e.finalized && restLeft == 0) {
            SystemWindow(label = stringResource(R.string.ex_rate_title)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("easy" to R.string.ex_rate_easy, "okay" to R.string.ex_rate_okay, "hard" to R.string.ex_rate_hard).forEach { (k, label) ->
                        RzChip(stringResource(label), false, { vm.rate(k) })
                    }
                }
            }
        }
        if (e.finalized) {
            xp?.let { Text(stringResource(R.string.ex_xp_gained, it), style = MaterialTheme.typography.displaySmall, color = RzColors.Cyan) }
            GlowButton(stringResource(R.string.action_done), onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }

    adjusting?.let { i ->
        var value by remember(i) { mutableIntStateOf(e.done.getOrNull(i) ?: e.amounts[i]) }
        AlertDialog(
            onDismissRequest = { adjusting = null },
            title = { Text(stringResource(R.string.ex_set, i + 1)) },
            text = { Stepper(value, { value = it }, max = e.amounts[i] * 3, step = if (e.unit == "seconds") 5 else 1) },
            confirmButton = { TextButton(onClick = { vm.setDone(i, value); adjusting = null }) { Text(stringResource(R.string.action_save)) } },
            dismissButton = { TextButton(onClick = { adjusting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun SetRow(index: Int, label: String, done: Int?, isNext: Boolean, finalized: Boolean, onDone: () -> Unit, onAdjust: () -> Unit) {
    SystemWindow(animatedEdge = isNext, contentPadding = 14.dp, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ex_set, index + 1), style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
                Text(if (done != null) "$done ✓" else label, style = MaterialTheme.typography.titleLarge, color = if (done != null) RzColors.Success else RzColors.TextPrimary)
            }
            if (!finalized) {
                if (done == null && isNext) GlowButton(stringResource(R.string.ex_tap_done), onClick = onDone)
                else if (done != null) TextButton(onClick = onAdjust) { Text(stringResource(R.string.ex_adjust)) }
            }
        }
    }
}

/** Counts a hold/walk up to the prescribed seconds; can be stopped early (counts what was done). */
@Composable
private fun HoldTimer(seconds: Int, onFinished: (Int) -> Unit) {
    var elapsed by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    LaunchedEffect(running, elapsed) {
        if (running && elapsed < seconds) { delay(1000); elapsed++ }
        if (running && elapsed >= seconds) { running = false; onFinished(seconds) }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val left = seconds - elapsed
        TimerRing(elapsed / seconds.toFloat(), if (left >= 120) "${left / 60}:%02d".format(left % 60) else "${left}s")
        if (!running) GlowButton(stringResource(R.string.ex_start_timer), onClick = { running = true })
        else TextButton(onClick = { running = false; onFinished(elapsed) }) { Text(stringResource(R.string.action_done)) }
    }
}
