package app.rankzero.android.feature.exercise

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.BackHeader
import app.rankzero.android.ui.amountText
import app.rankzero.android.ui.clockText
import app.rankzero.android.ui.exerciseCues
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.fewerOf
import app.rankzero.android.ui.moreOf
import app.rankzero.android.ui.spokenDuration
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.designsystem.component.ContentWithTrailing
import app.rankzero.core.designsystem.component.ExerciseFigure
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.Stepper
import app.rankzero.core.designsystem.component.SystemDialog
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemText
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.TimerRing
import app.rankzero.core.designsystem.component.reducedMotion
import app.rankzero.core.designsystem.component.rememberSystemHaptics
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltViewModel
class ExerciseViewModel @Inject constructor(private val quests: QuestRepository, private val player: PlayerRepository) : ViewModel() {
    private var date = ""
    private var position = 0
    private val _xp = MutableStateFlow<Int?>(null)
    val xp = _xp.asStateFlow()
    lateinit var exercise: StateFlow<QuestExerciseDto?>

    /** The next unfinished exercise of the same quest (null once this was the last one). */
    lateinit var next: StateFlow<QuestExerciseDto?>

    /** Where this exercise sits in the quest: (number from 1, count), or null before the quest loads. */
    lateinit var step: StateFlow<Pair<Int, Int>?>

    fun bind(date: String, position: Int) {
        if (this::exercise.isInitialized) return
        this.date = date
        this.position = position
        val quest = quests.observeQuest(date)
        exercise = quest.map { q -> q?.exercises?.firstOrNull { it.position == position } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
        next = quest.map { q -> q?.exercises?.firstOrNull { !it.finalized && it.position != position } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
        step = quest.map { q ->
            val list = q?.exercises.orEmpty()
            list.indexOfFirst { it.position == position }.takeIf { it >= 0 }?.let { it + 1 to list.size }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    fun setDone(setIndex: Int, amount: Int) = viewModelScope.launch { quests.completeSet(date, position, setIndex, amount) }

    private var ratingBusy = false

    fun rate(rating: String) {
        if (ratingBusy || exercise.value?.finalized == true) return
        ratingBusy = true
        viewModelScope.launch {
            try {
                val streak = player.cachedMe()?.status?.streak ?: 0
                _xp.value = quests.rate(date, position, rating, streak)
            } finally {
                ratingBusy = false
            }
        }
    }
}

internal fun remainingSeconds(endElapsedMs: Long, nowElapsedMs: Long): Int =
    if (endElapsedMs <= nowElapsedMs) 0 else ((endElapsedMs - nowElapsedMs + 999L) / 1000L).toInt()

internal fun elapsedSeconds(accumulatedMs: Long, startedElapsedMs: Long, nowElapsedMs: Long, targetSeconds: Int): Int {
    val totalMs = accumulatedMs + (nowElapsedMs - startedElapsedMs).coerceAtLeast(0L)
    return (totalMs / 1000L).toInt().coerceIn(0, targetSeconds)
}

@Composable
fun ExerciseScreen(date: String, position: Int, onClose: () -> Unit, onNext: (Int) -> Unit, vm: ExerciseViewModel = hiltViewModel()) {
    vm.bind(date, position)
    val ex by vm.exercise.collectAsStateWithLifecycle()
    val next by vm.next.collectAsStateWithLifecycle()
    val xp by vm.xp.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    val e = ex ?: return
    ExerciseContent(e, next, xp, onClose, onNext, onSetDone = { i, amount -> vm.setDone(i, amount) }, onRate = { vm.rate(it) }, step = step)
}

/** One exercise drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun ExerciseContent(
    e: QuestExerciseDto,
    next: QuestExerciseDto?,
    xp: Int?,
    onClose: () -> Unit,
    onNext: (Int) -> Unit,
    onSetDone: (setIndex: Int, amount: Int) -> Unit,
    onRate: (String) -> Unit,
    step: Pair<Int, Int>? = null,
    restAtStart: Int = 0, // screenshot tests only: open on a running rest timer
    clockMs: () -> Long = SystemClock::elapsedRealtime,
) {
    val scroll = rememberScrollState()
    // Bring the finish card into view the moment the exercise is rated.
    LaunchedEffect(e.finalized) { if (e.finalized) scroll.animateScrollTo(scroll.maxValue) }
    val haptics = rememberSystemHaptics()
    var restLeft by rememberSaveable { mutableIntStateOf(restAtStart) }
    var restTotal by rememberSaveable { mutableIntStateOf(restAtStart.coerceAtLeast(1)) } // the ring's full turn; "+15 s" grows it
    var restEndMs by rememberSaveable { mutableLongStateOf(if (restAtStart > 0) clockMs() + restAtStart * 1000L else 0L) }
    fun startRest(afterSet: Int) {
        if (afterSet < e.amounts.lastIndex && e.restS > 0) {
            restTotal = e.restS
            restLeft = e.restS
            restEndMs = clockMs() + e.restS * 1000L
        }
    }
    var timerFor by rememberSaveable { mutableStateOf<Int?>(null) } // set index whose hold/walk timer is running
    var adjusting by rememberSaveable { mutableStateOf<Int?>(null) }
    val activeTimer = timerFor?.takeIf { it in e.amounts.indices }
    val nextSet = e.done.indexOfFirst { it == null }
    val allSetsDone = nextSet == -1

    // Keep the screen awake while resting between sets or timing a hold/walk.
    val view = LocalView.current
    val keepAwake = restLeft > 0 || activeTimer != null
    DisposableEffect(view, keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }

    // Anchored to the monotonic clock so rest stays accurate across app switches; buzzes when done.
    LaunchedEffect(restLeft > 0, restEndMs) {
        if (restLeft <= 0) return@LaunchedEffect
        val startNow = clockMs()
        if (restEndMs == 0L || restEndMs - startNow > restTotal * 1000L + 2_000L) {
            restEndMs = startNow + restLeft * 1000L
        }
        while (isActive) {
            val now = clockMs()
            val left = remainingSeconds(restEndMs, now)
            restLeft = left
            if (left == 0) {
                restEndMs = 0L
                haptics.confirm()
                break
            }
            val wait = (restEndMs - now) - (left - 1) * 1000L
            delay(wait.coerceIn(50L, 1000L))
        }
    }
    // After the last set, bring the "how did that feel?" question into view.
    val rating = allSetsDone && !e.finalized && restLeft == 0
    LaunchedEffect(rating) { if (rating) scroll.animateScrollTo(scroll.maxValue) }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(scroll).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHeader(exerciseName(e.exerciseId), onBack = onClose, titleStyle = MaterialTheme.typography.headlineMedium) {
            // "2 / 4": where this exercise sits in today's quest (read out in full by TalkBack).
            step?.takeIf { it.second > 1 }?.let { (n, of) ->
                val desc = stringResource(R.string.ex_step_desc, n, of)
                Text(
                    stringResource(R.string.ex_step, n, of),
                    Modifier.padding(end = 4.dp).clearAndSetSemantics { text = AnnotatedString(desc) },
                    style = MaterialTheme.typography.labelLarge,
                    color = RzColors.Cyan,
                )
            }
        }
        ExerciseFigure(e.exerciseId, Modifier.fillMaxWidth().height(200.dp), framed = true)
        if (e.adapted) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(term("system_tuned"), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
                Text(systemLine("adapted_note"), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            }
        }
        SystemWindow(label = stringResource(R.string.ex_how_to), emphasis = false) {
            // Numbered steps with a hanging indent, so a wrapped line starts under the text, not the number.
            exerciseCues(e.exerciseId).forEachIndexed { i, cue ->
                // Number and step heard together: "1, Knees on the floor…".
                Row(Modifier.semantics(mergeDescendants = true) {}) {
                    Text("${i + 1}", Modifier.width(22.dp), style = MaterialTheme.typography.labelLarge, color = RzColors.Cyan)
                    Text(cue, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextPrimary)
                }
            }
            Text(systemLine("safety_stop"), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = RzColors.Warning)
        }

        when {
            restLeft > 0 -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SystemLabel(stringResource(R.string.ex_rest))
                TimerRing(restLeft / restTotal.toFloat(), "${restLeft}s", spoken = pluralStringResource(R.plurals.a11y_seconds, restLeft, restLeft))
                if (nextSet >= 0) {
                    Text(
                        stringResource(R.string.ex_next, stringResource(R.string.ex_set, nextSet + 1) + " · " + amountText(e.amounts[nextSet], e.unit, e.perSide)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = RzColors.TextMuted,
                    )
                }
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Need a little longer? Add 15 s (the ring grows with it) instead of starting the set early.
                    val moreDesc = stringResource(R.string.ex_rest_more_desc)
                    LineButton(
                        stringResource(R.string.ex_rest_more),
                        {
                            val now = clockMs()
                            val base = if (restEndMs > now) restEndMs else now + restLeft * 1000L
                            restEndMs = base + 15_000L
                            restLeft = remainingSeconds(restEndMs, now)
                            restTotal = maxOf(restTotal, restLeft)
                        },
                        Modifier.weight(1f).semantics { contentDescription = moreDesc },
                    )
                    LineButton(stringResource(R.string.action_skip), { restLeft = 0; restEndMs = 0L }, Modifier.weight(1f))
                }
            }
            activeTimer != null -> HoldTimer(seconds = e.amounts[activeTimer], clockMs = clockMs, onFinished = { secs ->
                onSetDone(activeTimer, secs); timerFor = null; startRest(activeTimer)
            })
            else -> SystemWindow(label = stringResource(R.string.ex_sets), modifier = Modifier.fillMaxWidth()) {
                // One window, a row per set: the set to do now is lit, done sets get a green tick.
                Column {
                    e.amounts.forEachIndexed { i, amount ->
                        if (i > 0) Box(Modifier.padding(start = 46.dp).fillMaxWidth().height(1.dp).background(RzColors.Line))
                        val done = e.done.getOrNull(i)
                        SetRow(
                            index = i, label = amountText(amount, e.unit, e.perSide), done = done,
                            doneLabel = done?.let { amountText(it, e.unit, e.perSide) }.orEmpty(), isNext = i == nextSet && !e.finalized, finalized = e.finalized,
                            onDone = {
                                if (e.unit == "seconds") timerFor = i
                                else { onSetDone(i, amount); startRest(i) }
                            },
                            onAdjust = { adjusting = i },
                        )
                    }
                }
            }
        }

        if (rating) {
            SystemWindow(label = stringResource(R.string.ex_rate_title)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("easy" to R.string.ex_rate_easy, "okay" to R.string.ex_rate_okay, "hard" to R.string.ex_rate_hard).forEach { (k, label) ->
                        RzChip(stringResource(label), false, { onRate(k) }, Modifier.weight(1f), role = Role.Button)
                    }
                }
            }
        }
        if (e.finalized) FinishCard(xp, next, onNext = { next?.let { onNext(it.position) } }, onClose = onClose)
    }

    adjusting?.takeIf { it in e.amounts.indices }?.let { i ->
        var value by remember(i) { mutableIntStateOf(e.done.getOrNull(i) ?: e.amounts[i]) }
        SystemDialog(
            onDismiss = { adjusting = null },
            title = stringResource(R.string.ex_set, i + 1),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { onSetDone(i, value); adjusting = null },
            dismissLabel = stringResource(R.string.action_cancel),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val timed = e.unit == "seconds"
                Stepper(
                    value,
                    { value = it },
                    less = if (timed) stringResource(R.string.a11y_less_time) else fewerOf(R.string.a11y_reps_unit),
                    more = if (timed) stringResource(R.string.a11y_more_time) else moreOf(R.string.a11y_reps_unit),
                    max = adjustMax(e.amounts[i], timed),
                    // A walk or jog moves by the minute (as its ladder does), a hold by 5 seconds, reps one at a time.
                    step = if (!timed) 1 else if (e.amounts[i] >= 120) 60 else 5,
                    text = if (timed) clockText(value) else value.toString(),
                    spoken = if (timed) spokenDuration(value) else pluralStringResource(R.plurals.amount_reps, value, value),
                )
            }
        }
    }
}

/**
 * The most a set can be adjusted to: 3× its prescription (the server's plausibility check), and
 * never past what the server accepts for one set (200 reps, 2 hours): an action it can't read
 * is dropped.
 */
internal fun adjustMax(amount: Int, timed: Boolean) = minOf(amount * 3, if (timed) 7200 else 200)

/**
 * The finish moment: XP pops in, then one button to keep the run going (straight into the next
 * exercise) or, after the last one, the quest-complete line and back to Today.
 */
@Composable
private fun FinishCard(xp: Int?, next: QuestExerciseDto?, onNext: () -> Unit, onClose: () -> Unit) {
    val instant = reducedMotion()
    val pop = remember { Animatable(if (instant) 1f else 0.6f) }
    val haptics = rememberSystemHaptics()
    LaunchedEffect(instant) {
        haptics.confirm()
        if (instant) pop.snapTo(1f)
        else pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    SystemWindow(label = stringResource(if (next == null) R.string.ex_quest_complete else R.string.ex_complete), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RzIconView(RzIcon.CHECK, RzColors.Success, size = 32.dp)
            xp?.let {
                Text(
                    stringResource(R.string.ex_xp_gained, it),
                    style = MaterialTheme.typography.displaySmall,
                    color = RzColors.Cyan,
                    modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                )
            }
        }
        if (next == null) {
            SystemText(systemLine("quest_complete"), style = MaterialTheme.typography.titleMedium, color = RzColors.TextPrimary)
            GlowButton(stringResource(R.string.ex_back_today), onClick = onClose, modifier = Modifier.fillMaxWidth())
        } else {
            GlowButton(stringResource(R.string.ex_next, exerciseName(next.exerciseId)), onClick = onNext, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.ex_back_today), color = RzColors.TextMuted)
            }
        }
    }
}

@Composable
private fun SetRow(index: Int, label: String, done: Int?, doneLabel: String, isNext: Boolean, finalized: Boolean, onDone: () -> Unit, onAdjust: () -> Unit) {
    val setName = stringResource(R.string.ex_set, index + 1)
    // Heard as one line, the tick in words: "Set 1, 8 reps, done".
    val spoken = setName + ", " + (if (done != null) doneLabel else label)
    val doneWord = stringResource(R.string.a11y_done)
    // The amount keeps its words whole at large text sizes; the action beside it wraps instead.
    ContentWithTrailing(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp),
        gap = 14.dp,
        trailing = {
            if (!finalized) {
                if (done == null && isNext) GlowButton(stringResource(R.string.ex_tap_done), onClick = onDone)
                else if (done != null) AdjustAction(onAdjust)
            }
        },
    ) {
        Row(
            Modifier.clearAndSetSemantics {
                text = AnnotatedString(spoken)
                if (done != null) stateDescription = doneWord
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SetMark(index + 1, done != null, isNext)
            Text(
                if (done != null) doneLabel else label,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                // The set to do now reads bright; done and later sets quieter.
                color = if (isNext || (finalized && done == null)) RzColors.TextPrimary else RzColors.TextMuted,
            )
        }
    }
}

/**
 * "Did fewer? Adjust": a quiet text action whose text ends on the window's edge, like the button
 * above it (no end padding). At large text sizes it wraps, right-aligned, within its share.
 */
@Composable
private fun AdjustAction(onAdjust: () -> Unit) {
    Text(
        stringResource(R.string.ex_adjust),
        Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onAdjust)
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
        style = MaterialTheme.typography.labelLarge,
        color = RzColors.Cyan,
        textAlign = TextAlign.End,
    )
}

/** The set's number in a circle: cyan for the set to do now, a green tick once it's done. */
@Composable
private fun SetMark(number: Int, done: Boolean, now: Boolean) {
    val color = when {
        done -> RzColors.Success
        now -> RzColors.Cyan
        else -> RzColors.TextMuted
    }
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (done || now) color.copy(alpha = 0.12f) else Color.Transparent)
            .border(1.5.dp, if (done || now) color.copy(alpha = 0.7f) else RzColors.Hairline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (done) RzIconView(RzIcon.CHECK, color, size = 16.dp)
        else Text(number.toString(), style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Counts a hold/walk up to the prescribed seconds; supports pause/resume and early finish. */
@Composable
private fun HoldTimer(
    seconds: Int,
    clockMs: () -> Long = SystemClock::elapsedRealtime,
    onFinished: (Int) -> Unit,
) {
    val target = seconds.coerceAtLeast(1)
    val haptics = rememberSystemHaptics()
    var accumulatedMs by rememberSaveable { mutableLongStateOf(0L) }
    var startedAtMs by rememberSaveable { mutableLongStateOf(0L) }
    var elapsed by rememberSaveable { mutableIntStateOf(0) }
    var running by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(running, target) {
        if (!running) return@LaunchedEffect
        while (isActive) {
            val now = clockMs()
            val sec = elapsedSeconds(accumulatedMs, startedAtMs, now, target)
            elapsed = sec
            if (sec >= target) {
                running = false
                accumulatedMs = target * 1000L
                haptics.confirm()
                onFinished(target)
                break
            }
            val totalMs = accumulatedMs + (now - startedAtMs).coerceAtLeast(0L)
            val wait = ((sec + 1) * 1000L - totalMs).coerceIn(50L, 1000L)
            delay(wait)
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val left = (target - elapsed).coerceAtLeast(0)
        TimerRing(
            elapsed / target.toFloat(),
            clockText(left),
            spoken = spokenDuration(left),
        )
        when {
            !running && elapsed == 0 && accumulatedMs == 0L -> GlowButton(
                stringResource(R.string.ex_start_timer),
                onClick = {
                    startedAtMs = clockMs()
                    running = true
                },
            )
            running -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                LineButton(
                    stringResource(R.string.ex_pause),
                    onClick = {
                        accumulatedMs += (clockMs() - startedAtMs).coerceAtLeast(0L)
                        elapsed = (accumulatedMs / 1000L).toInt().coerceIn(0, target)
                        running = false
                    },
                )
                TextButton(
                    onClick = {
                        val total = accumulatedMs + (clockMs() - startedAtMs).coerceAtLeast(0L)
                        running = false
                        onFinished((total / 1000L).toInt().coerceIn(0, target))
                    },
                ) { Text(stringResource(R.string.action_done)) }
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GlowButton(
                    stringResource(R.string.ex_resume),
                    onClick = {
                        startedAtMs = clockMs()
                        running = true
                    },
                )
                TextButton(onClick = { onFinished(elapsed) }) { Text(stringResource(R.string.action_done)) }
            }
        }
    }
}
