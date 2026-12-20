package app.rankzero.android.feature.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.Freshness
import app.rankzero.android.ui.Loading
import app.rankzero.android.ui.NoSignal
import app.rankzero.android.ui.OnReturn
import app.rankzero.android.ui.amountText
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.friendlyDate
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
import app.rankzero.core.designsystem.component.ProgressRing
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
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
import kotlinx.coroutines.Job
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
    private val freshness = Freshness()
    private var loadJob: Job? = null

    private val net = combine(offline, loading) { off, load -> off to load }
    val ui: StateFlow<TodayUi> = combine(date.flatMapLatest { quests.observeQuest(it) }, player.me, net, quests.pendingCount, date) { q, me, n, pending, d ->
        TodayUi(d, q, me, n.first, pending, n.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUi(LocalDate.now().toString()))

    /** Opening Today or coming back to it: load again on a new day or when the data is a few minutes old. */
    fun refreshIfStale() {
        if (loadJob?.isActive != true && freshness.stale()) refresh()
    }

    /**
     * Pull from the server, first telling it the phone's time zone if that changed (travel), so
     * both agree on what "today" is. Offline, or if the server's day isn't the phone's yet, today's
     * quest is built on the phone: Today never waits on the network.
     */
    fun refresh(): Job = viewModelScope.launch {
        loading.value = true
        try {
            val today = LocalDate.now().toString()
            date.value = today
            player.syncTimezone()
            val ok = quests.refresh().isSuccess
            offline.value = !ok
            quests.ensureLocalQuest(today, player.cachedMe())
            if (ok) {
                player.refreshMe()
                freshness.loaded()
            }
        } finally {
            loading.value = false
        }
    }.also { loadJob = it }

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
    var hour by remember { mutableIntStateOf(LocalTime.now().hour) }
    LaunchedEffect(Unit) { vm.refreshIfStale() }
    OnReturn {
        hour = LocalTime.now().hour
        vm.refreshIfStale()
    }
    TodayContent(ui, vm::takeXpGain, onRetry = { vm.refresh() }, onOpenExercise, onCheckin, hour = hour)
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
        QuestCard(q, firstDay = ui.me?.status?.questsCompleted == 0)
        val next = q.exercises.firstOrNull { !it.finalized }
        if (next != null) NextUp(next) { onOpenExercise(q.date, next.position) }
        // What's still to do comes first; finished exercises follow, ticked off.
        val (done, upcoming) = q.exercises.filter { it !== next }.partition { it.finalized }
        val log = upcoming + done
        if (log.isNotEmpty()) QuestLog(log) { e -> onOpenExercise(q.date, e.position) }
        when {
            q.checkedIn -> CheckinDone { onCheckin(q.date) }
            // While exercises remain they are the main action; afterwards the check-in is the one thing left.
            next != null -> LineButton(term("daily_checkin"), onClick = { onCheckin(q.date) }, modifier = Modifier.fillMaxWidth())
            else -> GlowButton(term("daily_checkin"), onClick = { onCheckin(q.date) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A small spaced-caps hello over the Challenger's name, and the streak beside it. */
@Composable
private fun Greeting(me: MeDto?, hour: Int) {
    val name = me?.profile?.username ?: term("player")
    val (hello, full) = when (hour) {
        in 5..11 -> R.string.today_hello_morning to R.string.today_greet_morning
        in 12..17 -> R.string.today_hello_afternoon to R.string.today_greet_afternoon
        else -> R.string.today_hello_evening to R.string.today_greet_evening
    }
    val spoken = stringResource(full, name)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.weight(1f).clearAndSetSemantics {
                heading()
                text = AnnotatedString(spoken) // "Good morning, Kestrel", not the two lines apart
            },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                stringResource(hello).uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                color = RzColors.SoftCyan,
            )
            Text(name, style = MaterialTheme.typography.headlineMedium, color = RzColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val streak = me?.status?.streak ?: 0
        if (streak > 0) StreakPill(streak)
    }
}

/** Flame and day count in an amber pill. */
@Composable
private fun StreakPill(days: Int) {
    val label = stringResource(R.string.today_streak, days)
    Row(
        Modifier
            .clearAndSetSemantics { text = AnnotatedString(label) }
            .clip(CircleShape)
            .background(RzColors.Warning.copy(alpha = 0.08f))
            .border(1.dp, RzColors.Warning.copy(alpha = 0.35f), CircleShape)
            .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RzIconView(RzIcon.FLAME, RzColors.Warning, size = 18.dp)
        Text(days.toString(), style = MaterialTheme.typography.labelLarge, color = RzColors.Warning)
    }
}

/** Rank, level and XP to the next level: the progress you came back for, always in view. */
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
    val fraction = if (s.xpForNextLevel == 0) 1f else s.xpIntoLevel / s.xpForNextLevel.toFloat()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        // The line beside the badge names the rank, so a screen reader hears it once: "Rank E · Lv. 4, 140 / 400 XP".
        RankBadge(runCatching { Rank.valueOf(s.rank) }.getOrDefault(Rank.F), size = 48.dp, progress = fraction, contentDescription = null)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    // No-break spaces keep "Rank E" and "Lv. 4" whole when large text wraps the line.
                    term("rank") + "\u00A0" + s.rank + " · " + stringResource(R.string.status_level, s.level),
                    style = MaterialTheme.typography.labelLarge,
                    color = RzColors.TextPrimary,
                    modifier = Modifier.weight(1f).alignByBaseline(),
                )
                AnimatedVisibility(
                    visible = gain > 0,
                    enter = fadeIn() + slideInVertically { it },
                    exit = fadeOut() + slideOutVertically { -it },
                ) {
                    Text(
                        stringResource(R.string.today_xp_gain, gain),
                        style = MaterialTheme.typography.labelMedium,
                        color = RzColors.Cyan,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Text(
                    stringResource(R.string.status_xp, s.xpIntoLevel, s.xpForNextLevel),
                    style = MaterialTheme.typography.labelMedium,
                    color = RzColors.TextMuted,
                    modifier = Modifier.alignByBaseline(),
                )
            }
            EnergyBar(fraction)
        }
    }
}

/**
 * The System's line at the top of Today. The quest's own line ("Today's quest is ready") is about
 * the start of the day, so once it's done the done line takes over; a pain day keeps its line,
 * which carries the advice to see a professional.
 */
internal fun headlineKey(messageKey: String, complete: Boolean): String =
    if (complete && !messageKey.startsWith("quest_pain")) "quest_complete" else messageKey

/** The System's line for today, with a ring for how much of the quest is done. */
@Composable
private fun QuestCard(q: QuestDto, firstDay: Boolean) {
    val restDay = q.exercises.isEmpty()
    val complete = !restDay && q.completion >= 100
    SystemWindow(label = term("system"), code = remember(q.date) { friendlyDate(q.date) }) {
        // Read together, so the ring's number has its meaning: "55%. Today's quest is ready. 1 of 4 done".
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!restDay) {
                ProgressRing(q.completion / 100f, color = if (complete) RzColors.Success else null) {
                    if (complete) RzIconView(RzIcon.CHECK, RzColors.Success, size = 26.dp)
                    else Text(stringResource(R.string.today_percent, q.completion), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = RzColors.TextPrimary)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SystemText(systemLine(headlineKey(q.messageKey, complete)), style = MaterialTheme.typography.titleMedium, color = RzColors.TextPrimary)
                when {
                    restDay -> {}
                    complete -> Text(stringResource(R.string.today_complete), style = MaterialTheme.typography.labelMedium, color = RzColors.Success)
                    else -> Text(
                        stringResource(R.string.today_count, q.exercises.count { it.finalized }, q.exercises.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = RzColors.TextMuted,
                    )
                }
                if (q.source == "ai") TunedMark()
            }
        }
        when {
            firstDay && !restDay && !complete -> SystemText(systemLine("first_day"), style = MaterialTheme.typography.bodyMedium, color = RzColors.Cyan)
            restDay -> Text(stringResource(R.string.today_rest_body), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            complete -> Text(
                stringResource(if (q.checkedIn) R.string.today_done_body_checked else R.string.today_done_body),
                style = MaterialTheme.typography.bodyMedium,
                color = RzColors.TextMuted,
            )
        }
    }
}

/** The one thing to do now: big figure, plain amount, a pip per set, one button. */
@Composable
private fun NextUp(e: QuestExerciseDto, onStart: () -> Unit) {
    val doneSets = e.done.count { it != null }
    SystemWindow(label = stringResource(R.string.today_next_up), emphasis = true, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            ExerciseFigure(e.exerciseId, Modifier.size(92.dp), framed = true)
            // One stop: "Chair squat, 3 × 10 reps, 2 of 3 sets done".
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(exerciseName(e.exerciseId), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
                Text(setsText(e), style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
                SetPips(doneSets, e.amounts.size)
                if (e.adapted) TunedMark()
            }
        }
        GlowButton(
            stringResource(if (doneSets > 0) R.string.today_continue else R.string.today_start),
            onClick = onStart,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** One short bar per set, lit once the set is done. */
@Composable
private fun SetPips(done: Int, total: Int) {
    val label = stringResource(R.string.today_sets_done, done, total)
    Row(
        // Said as text, not a description, so it joins the name and amount beside it instead of replacing them.
        Modifier.padding(top = 2.dp).clearAndSetSemantics { this.text = AnnotatedString(label) },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(total.coerceAtMost(12)) { i ->
            Box(
                Modifier
                    .size(width = 18.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(if (i < done) RzColors.Cyan else RzColors.Track),
            )
        }
    }
}

/** The rest of today's quest: what's left, then what's done (ticked). Each row opens its exercise. */
@Composable
private fun QuestLog(exercises: List<QuestExerciseDto>, onOpen: (QuestExerciseDto) -> Unit) {
    SystemWindow(label = stringResource(R.string.today_quest_log), modifier = Modifier.fillMaxWidth()) {
        Column {
            exercises.forEachIndexed { i, e ->
                if (i > 0) Box(Modifier.padding(start = 58.dp).fillMaxWidth().height(1.dp).background(RzColors.Line))
                ExerciseRow(e) { onOpen(e) }
            }
        }
    }
}

/** Compact row: small figure, name and amount, then a tick when it's done. */
@Composable
private fun ExerciseRow(e: QuestExerciseDto, onClick: () -> Unit) {
    val done = stringResource(R.string.a11y_done)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            // The tick says it with a picture; a screen reader says it in words: "Crunch, 2 × 12 reps, done".
            .semantics { if (e.finalized) stateDescription = done }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ExerciseFigure(e.exerciseId, Modifier.size(44.dp), animate = false, framed = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                exerciseName(e.exerciseId),
                style = MaterialTheme.typography.titleSmall,
                color = if (e.finalized) RzColors.TextMuted else RzColors.TextPrimary,
            )
            Text(setsText(e), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
        }
        if (e.finalized) RzIconView(RzIcon.CHECK, RzColors.Success, size = 20.dp)
        else RzIconView(RzIcon.CHEVRON, RzColors.TextFaint, size = 18.dp)
    }
}

/** Shown once today's check-in is saved: a calm green bar, button-shaped, and a way to change the answers. */
@Composable
private fun CheckinDone(onUpdate: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(RzColors.Success.copy(alpha = 0.06f))
            .border(1.dp, RzColors.Success.copy(alpha = 0.3f), shape)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RzIconView(RzIcon.CHECK, RzColors.Success, size = 18.dp)
        Text(stringResource(R.string.today_checkin_done), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = RzColors.Success)
        TextButton(onClick = onUpdate) { Text(stringResource(R.string.today_checkin_update)) }
    }
}

@Composable
private fun setsText(e: QuestExerciseDto): String {
    val first = e.amounts.firstOrNull() ?: return ""
    return stringResource(R.string.exercise_sets, e.amounts.size, amountText(first, e.unit, e.perSide)) +
        if (e.amounts.distinct().size > 1) " (" + e.amounts.joinToString(" · ") + ")" else ""
}

/** Small marker for a quest or exercise the System tuned (ADR-0013). */
@Composable
private fun TunedMark() {
    Text(term("system_tuned"), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
}
