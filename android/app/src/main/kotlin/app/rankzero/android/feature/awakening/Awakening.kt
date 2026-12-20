package app.rankzero.android.feature.awakening

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.amountText
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.fewerOf
import app.rankzero.android.ui.moreOf
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.core.data.network.AwakeningRequest
import app.rankzero.core.data.network.AwakeningResultDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.ExerciseFigure
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.StatRow
import app.rankzero.core.designsystem.component.StepProgress
import app.rankzero.core.designsystem.component.Stepper
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.rememberStatColumns
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AwkStep { PUSH, LEGS, CORE, CARDIO, RESULT }

data class AwkUi(
    val step: AwkStep = AwkStep.PUSH,
    val pushups: Int = 0,
    val partial: Boolean = false,
    val squats: Int = 0,
    val core: Int = 0,
    val cardioMinutes: Int = 10,
    val jog: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val result: AwakeningResultDto? = null,
)

@HiltViewModel
class AwakeningViewModel @Inject constructor(private val player: PlayerRepository, private val gameData: app.rankzero.core.data.repository.GameData) : ViewModel() {
    /** The unit of [track]'s [stage]; reps for a track or stage a newer server added, which this version can't look up. */
    fun unitOf(track: String, stage: Int): String =
        app.rankzero.core.domain.game.Track.of(track)?.let { gameData.config.stageOrNull(it, stage) }?.unit?.name?.lowercase() ?: "reps"

    private val _ui = MutableStateFlow(AwkUi())
    val ui = _ui.asStateFlow()

    fun edit(f: (AwkUi) -> AwkUi) = _ui.update(f)
    fun back() {
        if (_ui.value.busy) return
        _ui.update { it.copy(step = AwkStep.entries[(it.step.ordinal - 1).coerceAtLeast(0)]) }
    }

    fun next() {
        val s = _ui.value
        if (s.busy) return
        if (s.step != AwkStep.CARDIO) { _ui.update { it.copy(step = AwkStep.entries[it.step.ordinal + 1]) }; return }
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = player.awakening(AwakeningRequest(s.pushups, s.partial, s.squats, s.core, s.cardioMinutes, if (s.jog) "jog" else "walk"))
            _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage(), result = r.getOrNull(), step = if (r.isSuccess) AwkStep.RESULT else it.step) }
        }
    }

    fun finish() {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = player.finishAwakening()
            _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage()) }
        }
    }
}

@Composable
fun AwakeningScreen(vm: AwakeningViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    AwakeningContent(ui, vm::unitOf, onEdit = { vm.edit(it) }, onBack = vm::back, onNext = vm::next, onFinish = { vm.finish() })
}

/** The Awakening test drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun AwakeningContent(
    ui: AwkUi,
    unitOf: (String, Int) -> String,
    onEdit: ((AwkUi) -> AwkUi) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onFinish: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (ui.step != AwkStep.RESULT) {
            val tests = AwkStep.entries.size - 1 // the result isn't a test
            StepProgress("${term("awakening")} · ${stringResource(R.string.onb_step, ui.step.ordinal + 1, tests)}", ui.step.ordinal + 1, tests)
            if (ui.step == AwkStep.PUSH) Text(systemLine("awakening_intro"), style = MaterialTheme.typography.bodyLarge, color = RzColors.TextPrimary)
        }
        when (ui.step) {
            AwkStep.PUSH -> TestStep(R.string.awk_pushups_title, R.string.awk_pushups_help, "full_pushup") {
                Stepper(ui.pushups, { v -> onEdit { it.copy(pushups = v, partial = false) } }, fewerOf(R.string.a11y_pushups), moreOf(R.string.a11y_pushups), max = 200, wide = true)
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RzChip(stringResource(R.string.awk_pushups_zero), ui.pushups == 0 && !ui.partial, { onEdit { it.copy(pushups = 0, partial = false) } }, Modifier.weight(1f), role = Role.RadioButton)
                    RzChip(stringResource(R.string.awk_pushups_partial), ui.partial, { onEdit { it.copy(pushups = 0, partial = true) } }, Modifier.weight(1f), role = Role.RadioButton)
                }
            }
            AwkStep.LEGS -> TestStep(R.string.awk_squats_title, R.string.awk_squats_help, "bodyweight_squat") {
                Stepper(ui.squats, { v -> onEdit { it.copy(squats = v) } }, fewerOf(R.string.a11y_squats), moreOf(R.string.a11y_squats), max = 300, wide = true)
            }
            AwkStep.CORE -> TestStep(R.string.awk_core_title, R.string.awk_core_help, "crunch") {
                Stepper(ui.core, { v -> onEdit { it.copy(core = v) } }, fewerOf(R.string.a11y_crunches), moreOf(R.string.a11y_crunches), max = 300, wide = true)
            }
            AwkStep.CARDIO -> TestStep(R.string.awk_cardio_title, R.string.awk_cardio_help, if (ui.jog) "easy_jog" else "easy_walk") {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RzChip(stringResource(R.string.awk_walk), !ui.jog, { onEdit { it.copy(jog = false) } }, Modifier.weight(1f), role = Role.RadioButton)
                    RzChip(stringResource(R.string.awk_jog), ui.jog, { onEdit { it.copy(jog = true) } }, Modifier.weight(1f), role = Role.RadioButton)
                }
                Stepper(
                    ui.cardioMinutes,
                    { v -> onEdit { it.copy(cardioMinutes = v) } },
                    fewerOf(R.string.a11y_minutes_unit),
                    moreOf(R.string.a11y_minutes_unit),
                    max = 180,
                    text = stringResource(R.string.amount_minutes, ui.cardioMinutes),
                    spoken = pluralStringResource(R.plurals.a11y_minutes, ui.cardioMinutes, ui.cardioMinutes),
                    wide = true,
                )
            }
            AwkStep.RESULT -> ui.result?.let { AwakeningResult(it, busy = ui.busy, unitOf = unitOf, onBegin = onFinish) }
        }
        ui.error?.let { Text(it, color = RzColors.Warning) }
        if (ui.step != AwkStep.RESULT) {
            Text(systemLine("safety_stop"), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (ui.step != AwkStep.PUSH) LineButton(stringResource(R.string.action_back), onClick = onBack, enabled = !ui.busy)
                GlowButton(stringResource(if (ui.step == AwkStep.CARDIO) R.string.awk_submit else R.string.action_continue), onClick = onNext, loading = ui.busy, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TestStep(title: Int, help: Int, figure: String, content: @Composable () -> Unit) {
    SystemWindow(label = stringResource(title)) {
        ExerciseFigure(figure, Modifier.fillMaxWidth().height(150.dp), framed = true) // the Halo disc, as on Exercise; the window label names it
        Text(stringResource(help), style = MaterialTheme.typography.bodyLarge, color = RzColors.TextPrimary)
        content()
    }
}

@Composable
private fun AwakeningResult(r: AwakeningResultDto, busy: Boolean, unitOf: (String, Int) -> String, onBegin: () -> Unit) {
    val instant = app.rankzero.core.designsystem.component.reducedMotion()
    var shown by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(if (instant) 6 else 0) }
    LaunchedEffect(instant) {
        if (instant) {
            shown = 6
        } else {
            for (i in (shown + 1)..6) { delay(350); shown = i }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(shown >= 1, enter = fadeIn(tween(600))) { RankBadge(runCatching { Rank.valueOf(r.rank) }.getOrDefault(Rank.F), size = 96.dp) }
        AnimatedVisibility(shown >= 1, enter = fadeIn(tween(600))) {
            Text(systemLine("awakening_result"), Modifier.fillMaxWidth(), style = MaterialTheme.typography.headlineMedium, color = RzColors.TextPrimary, textAlign = TextAlign.Center)
        }
        SystemWindow(label = stringResource(R.string.awk_result_starting), modifier = Modifier.fillMaxWidth()) {
            r.tracks.forEachIndexed { i, t ->
                AnimatedVisibility(shown >= i + 2, enter = fadeIn(tween(500)) + slideInVertically { it / 2 }) {
                    // As on Status: track and stage in small caps over the exercise, the dose on the same
                    // baseline, then the ladder.
                    Column(
                        // One stop per track: "Push · Stage 2 of 8, Knee push-up, 3 × 8".
                        Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics(mergeDescendants = true) {},
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row {
                            Column(Modifier.weight(1f).alignBy(LastBaseline), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${term("track_${t.track}")} · ${stringResource(R.string.awk_result_stage, t.stage + 1, t.stageCount)}".uppercase(),
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                    color = RzColors.TextMuted,
                                )
                                Text(exerciseName(t.exerciseId), style = MaterialTheme.typography.titleSmall, color = RzColors.TextPrimary)
                            }
                            Text(
                                t.amounts.firstOrNull()?.let { first ->
                                    stringResource(R.string.exercise_sets, t.amounts.size, amountText(first, unitOf(t.track, t.stage), false))
                                }.orEmpty(),
                                Modifier.alignBy(LastBaseline),
                                style = MaterialTheme.typography.labelMedium,
                                color = RzColors.Cyan,
                            )
                        }
                        EnergyBar((t.stage + 1) / t.stageCount.toFloat(), segments = t.stageCount)
                    }
                }
            }
        }
        // The stats sit in their own window, like the starting point above and Status later on.
        AnimatedVisibility(shown >= 6, enter = fadeIn(tween(600))) {
            SystemWindow(label = stringResource(R.string.awk_result_stats), emphasis = false, modifier = Modifier.fillMaxWidth()) {
                val stats = listOf(
                    term("stat_strength") to r.stats.strength,
                    term("stat_endurance") to r.stats.endurance,
                    term("stat_agility") to r.stats.agility,
                    term("stat_vitality") to r.stats.vitality,
                )
                val columns = rememberStatColumns(stats.map { it.first }, stats.map { it.second })
                stats.forEach { (name, value) -> StatRow(name, value, value / 20f, columns = columns) }
            }
        }
        GlowButton(stringResource(R.string.awk_begin_quests), onClick = onBegin, enabled = shown >= 6, loading = busy, modifier = Modifier.fillMaxWidth())
    }
}
