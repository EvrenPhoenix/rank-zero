package app.rankzero.android.feature.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.Loading
import app.rankzero.android.ui.NoSignal
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.android.ui.friendlyDate
import app.rankzero.android.ui.amountText
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.QuestDto
import app.rankzero.core.data.network.QuestExerciseDto
import app.rankzero.core.data.network.StatusDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.ExerciseFigure
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemStatus
import app.rankzero.core.designsystem.component.SystemText
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.rememberSystemHaptics
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TodayUi(val date: String, val quest: QuestDto? = null, val me: MeDto? = null, val offline: Boolean = false, val pending: Int = 0, val loading: Boolean = true)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(private val quests: QuestRepository, private val player: PlayerRepository) : ViewModel() {
    private val date = MutableStateFlow(LocalDate.now().toString())
    private val offline = MutableStateFlow(false)
    private val loading = MutableStateFlow(true)
    private var seenXp: Int? = null

    private val net = combine(offline, loading) { off, load -> off to load }
    val ui: StateFlow<TodayUi> = combine(date.flatMapLatest { quests.observeQuest(it) }, player.me, net, quests.pendingCount, date) { q, me, n, pending, d ->
        TodayUi(d, q, me, n.first, pending, n.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi(LocalDate.now().toString()))

    /** Called on open: new day? -> pull from the server; offline -> build today's quest on the phone. */
    fun refresh() = viewModelScope.launch {
        loading.value = true
        try {
            date.value = LocalDate.now().toString()
            val ok = quests.refresh().isSuccess
            offline.value = !ok
            if (!ok) quests.ensureLocalQuest(date.value, player.cachedMe())
            if (ok) player.refreshMe()
        } finally {
            loading.value = false
        }
    }

    /** XP earned since Today last showed the bar (0 the first time). Lives as long as the Today tab does. */
    fun takeXpGain(xp: Int): Int {
        val gain = seenXp?.let { xp - it } ?: 0
        seenXp = xp
        return gain.coerceAtLeast(0)
    }
}

@Composable
fun TodayScreen(onOpenExercise: (String, Int) -> Unit, onCheckin: (String) -> Unit, vm: TodayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    TodayContent(ui, vm::takeXpGain, onRetry = { vm.refresh() }, onOpenExercise, onCheckin)
}

/** Today drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun TodayContent(
    ui: TodayUi,
    takeXpGain: (Int) -> Int,
    onRetry: () -> Unit,
    onOpenExercise: (String, Int) -> Unit,
    onCheckin: (String) -> Unit,
    /** Hour of day for the greeting; screenshot tests pin it so shots don't change with the clock. */
    hour: Int = remember { LocalTime.now().hour },
) {
    val q = ui.quest
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Greeting(ui.me, hour)
        ui.me?.status?.let { PlayerHud(it, takeXpGain) }
        // Only speak up when something is off: "online" is the normal state and needs no badge.
        when {
            ui.offline && q != null -> SystemStatus(systemLine("hud_offline"), RzColors.Warning, pulsing = false)
            ui.pending > 0 -> SystemStatus(systemLine("hud_syncing") + " · ${ui.pending}", RzColors.Cyan, pulsing = true)
        }
        if (q == null) {
            // Nothing saved for today yet: wait for the server, or say plainly that it can't be reached.
            if (ui.offline && !ui.loading) NoSignal(onRetry = onRetry) else Loading()
            return@Column
        }
        SystemWindow(label = term("system"), code = remember(q.date) { friendlyDate(q.date) }) {
            SystemText(systemLine(q.messageKey), style = MaterialTheme.typography.titleMedium, color = RzColors.TextPrimary)
            if (q.source == "ai") TunedMark()
            if (ui.me?.status?.questsCompleted == 0 && q.exercises.isNotEmpty() && q.completion < 100) {
                SystemText(systemLine("first_day"), style = MaterialTheme.typography.bodyMedium, color = RzColors.Cyan)
            }
            if (q.exercises.isNotEmpty()) {
                EnergyBar(q.completion / 100f)
                Text(
                    if (q.completion >= 100) stringResource(R.string.today_complete) else stringResource(R.string.today_progress, q.completion),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (q.completion >= 100) RzColors.Success else RzColors.TextMuted,
                )
            }
        }
        val next = q.exercises.firstOrNull { !it.finalized }
        if (next != null) {
            NextUp(next) { onOpenExercise(q.date, next.position) }
            // What's still to do comes first; finished exercises sit in their own group below it.
            val (done, upcoming) = q.exercises.filter { it !== next }.partition { it.finalized }
            if (upcoming.isNotEmpty()) {
                SystemLabel(stringResource(R.string.today_then))
                upcoming.forEach { e -> ExerciseRow(e) { onOpenExercise(q.date, e.position) } }
            }
            if (done.isNotEmpty()) {
                SystemLabel(stringResource(R.string.today_done_list))
                done.forEach { e -> ExerciseRow(e) { onOpenExercise(q.date, e.position) } }
            }
            if (q.checkedIn) CheckinDone(Modifier.align(Alignment.CenterHorizontally)) { onCheckin(q.date) }
            else LineButton(term("daily_checkin"), onClick = { onCheckin(q.date) }, modifier = Modifier.align(Alignment.CenterHorizontally))
        } else {
            // Rest day or quest complete: the check-in is the one thing left to do.
            DoneCard(restDay = q.exercises.isEmpty(), checkedIn = q.checkedIn)
            q.exercises.forEach { e -> ExerciseRow(e) { onOpenExercise(q.date, e.position) } }
            if (q.checkedIn) CheckinDone(Modifier.align(Alignment.CenterHorizontally)) { onCheckin(q.date) }
            else GlowButton(term("daily_checkin"), onClick = { onCheckin(q.date) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Shown once today's check-in is saved: a calm confirmation, and a way to change the answers. */
@Composable
private fun CheckinDone(modifier: Modifier = Modifier, onUpdate: () -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RzIconView(RzIcon.CHECK, RzColors.Success, size = 18.dp)
        Text(stringResource(R.string.today_checkin_done), style = MaterialTheme.typography.labelLarge, color = RzColors.Success)
        TextButton(onClick = onUpdate) { Text(stringResource(R.string.today_checkin_update)) }
    }
}

@Composable
private fun Greeting(me: MeDto?, hour: Int) {
    val name = me?.profile?.username ?: term("player")
    val res = when (hour) {
        in 5..11 -> R.string.today_greet_morning
        in 12..17 -> R.string.today_greet_afternoon
        else -> R.string.today_greet_evening
    }
    ScreenHeader(stringResource(res, name))
}

/** Rank, level, XP to the next level and the streak: the progress you came back for, always in view. */
@Composable
private fun PlayerHud(s: StatusDto, takeXpGain: (Int) -> Int) {
    var gain by remember { mutableIntStateOf(0) }
    val haptics = rememberSystemHaptics()
    LaunchedEffect(s.xp) {
        val g = takeXpGain(s.xp)
        if (g > 0) {
            gain = g
            haptics.confirm()
            delay(2_600)
            gain = 0
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        RankBadge(runCatching { Rank.valueOf(s.rank) }.getOrDefault(Rank.F), size = 44.dp, progress = if (s.xpForNextLevel == 0) 1f else s.xpIntoLevel / s.xpForNextLevel.toFloat())
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    term("rank") + " " + s.rank + " · " + stringResource(R.string.status_level, s.level),
                    style = MaterialTheme.typography.labelLarge,
                    color = RzColors.TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                AnimatedVisibility(
                    visible = gain > 0,
                    enter = fadeIn() + slideInVertically { it },
                    exit = fadeOut() + slideOutVertically { -it },
                ) {
                    Text(
                        stringResource(R.string.today_xp_gain, gain),
                        style = MaterialTheme.typography.labelLarge,
                        color = RzColors.Cyan,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            EnergyBar(if (s.xpForNextLevel == 0) 1f else s.xpIntoLevel / s.xpForNextLevel.toFloat())
            Text(stringResource(R.string.status_xp, s.xpIntoLevel, s.xpForNextLevel), style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted)
        }
        if (s.streak > 0) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RzIconView(RzIcon.FLAME, RzColors.Warning, size = 22.dp)
                Text(s.streak.toString(), style = MaterialTheme.typography.labelLarge, color = RzColors.Warning)
            }
        }
    }
}

/** The one thing to do now: big figure, plain amount, one button. */
@Composable
private fun NextUp(e: QuestExerciseDto, onStart: () -> Unit) {
    val doneSets = e.done.count { it != null }
    SystemWindow(label = stringResource(R.string.today_next_up), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ExerciseFigure(e.exerciseId, exerciseName(e.exerciseId), Modifier.size(96.dp), framed = true)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(exerciseName(e.exerciseId), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
                if (e.adapted) TunedMark()
                Text(setsText(e), style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
                if (doneSets > 0) Text("$doneSets / ${e.amounts.size}", style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
            }
        }
        GlowButton(
            stringResource(if (doneSets > 0) R.string.today_continue else R.string.today_start),
            onClick = onStart,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DoneCard(restDay: Boolean, checkedIn: Boolean) {
    SystemWindow(label = term(if (restDay) "rest_day" else "daily_quest"), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!restDay) RzIconView(RzIcon.CHECK, RzColors.Success, size = 32.dp)
            Text(
                stringResource(
                    when {
                        restDay -> R.string.today_rest_body
                        checkedIn -> R.string.today_done_body_checked
                        else -> R.string.today_done_body
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = RzColors.TextMuted,
            )
        }
    }
}

/** Compact row for the rest of the quest. */
@Composable
private fun ExerciseRow(e: QuestExerciseDto, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ExerciseFigure(e.exerciseId, exerciseName(e.exerciseId), Modifier.size(44.dp), animate = false, framed = true)
        Column(Modifier.weight(1f)) {
            Text(
                exerciseName(e.exerciseId),
                style = MaterialTheme.typography.titleSmall,
                color = if (e.finalized) RzColors.TextMuted else RzColors.TextPrimary,
            )
            Text(setsText(e), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
        }
        if (e.finalized) RzIconView(RzIcon.CHECK, RzColors.Success, size = 24.dp) else Spacer(Modifier.size(24.dp))
    }
}

@Composable
private fun setsText(e: QuestExerciseDto): String =
    stringResource(R.string.exercise_sets, e.amounts.size, amountText(e.amounts.first(), e.unit, e.perSide)) +
        if (e.amounts.distinct().size > 1) " (" + e.amounts.joinToString(" · ") + ")" else ""

/** Small marker for a quest or exercise the System tuned (ADR-0013). */
@Composable
private fun TunedMark() {
    Text(term("system_tuned"), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
}
