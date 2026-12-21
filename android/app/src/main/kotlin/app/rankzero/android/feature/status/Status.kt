package app.rankzero.android.feature.status

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.feature.share.ShareCardData
import app.rankzero.android.feature.share.ShareCardDialog
import app.rankzero.android.ui.Freshness
import app.rankzero.android.ui.Loading
import app.rankzero.android.ui.NoSignal
import app.rankzero.android.ui.OnReturn
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.android.ui.amountText
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.NextRankDto
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.designsystem.component.AvatarSigil
import app.rankzero.core.designsystem.component.AvatarSpec
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.StatRow
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.rememberStatColumns
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.domain.game.Track
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class StatusViewModel @Inject constructor(private val player: PlayerRepository, val gameData: GameData) : ViewModel() {
    val me = player.me.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _failed = MutableStateFlow(false)
    /** True when the last refresh failed; only matters while nothing is saved on the phone yet. */
    val failed = _failed.asStateFlow()
    private val freshness = Freshness()

    /** Opening Status or coming back to it: load again on a new day or when the data is a few minutes old. */
    fun refreshIfStale() {
        if (freshness.stale()) refresh()
    }

    fun refresh() = viewModelScope.launch {
        _failed.value = false
        val ok = player.refreshMe().isSuccess
        _failed.value = !ok
        if (ok) freshness.loaded()
    }
}

/** The Status window: who you are, the next goal, your numbers and your ladders. Bars charge up on open. */
@Composable
fun StatusScreen(vm: StatusViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshIfStale() }
    OnReturn(vm::refreshIfStale)
    StatusContent(me, failed, vm.gameData, onRetry = { vm.refresh() })
}

/** Status drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun StatusContent(me: MeDto?, failed: Boolean, gameData: GameData, onRetry: () -> Unit) {
    val s = me?.status
    if (s == null) {
        // First launch with nothing saved yet: wait for the server, or say plainly that it can't be reached.
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp)) {
            if (failed) NoSignal(onRetry = onRetry) else Loading()
        }
        return
    }
    val p = me.profile
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenHeader(stringResource(R.string.tab_status))
        SystemWindow(label = stringResource(R.string.status_profile)) {
            val xp = if (s.xpForNextLevel == 0) 1f else s.xpIntoLevel / s.xpForNextLevel.toFloat()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val avatar = gameData.avatars.firstOrNull { it.id == p?.avatarId } ?: gameData.avatars.first()
                AvatarSigil(AvatarSpec(avatar.id, avatar.shape, avatar.palette, avatar.glyph), size = 64.dp)
                // Name and title heard together; the badge then says "Rank E".
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(p?.username ?: term("player"), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    p?.equippedTitleId?.let { id ->
                        app.rankzero.core.designsystem.component.OrnamentalTitleFrame(
                            name = titleName(id),
                            rarity = app.rankzero.core.designsystem.component.rarityForTitle(id),
                            frameId = app.rankzero.core.designsystem.component.frameIdForTitle(id),
                            unlocked = true,
                            size = app.rankzero.core.designsystem.component.TitleFrameSize.INLINE,
                        )
                    }
                }
                RankBadge(runCatching { Rank.valueOf(s.rank) }.getOrDefault(Rank.F), size = 56.dp, progress = xp)
            }
            // Level and XP on one line above the bar, as on Today (heard together: "Lv. 4, 140 / 400 XP").
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row {
                    Text(stringResource(R.string.status_level, s.level), Modifier.weight(1f).alignByBaseline(), style = MaterialTheme.typography.labelLarge, color = RzColors.Cyan)
                    Text(stringResource(R.string.status_xp, s.xpIntoLevel, s.xpForNextLevel), Modifier.alignByBaseline(), style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
                }
                EnergyBar(xp)
            }
            Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(RzColors.Line))
            val stats = listOf(
                term("stat_strength") to s.stats.strength,
                term("stat_endurance") to s.stats.endurance,
                term("stat_agility") to s.stats.agility,
                term("stat_vitality") to s.stats.vitality,
            )
            val columns = rememberStatColumns(stats.map { it.first }, stats.map { it.second })
            stats.forEach { (name, value) -> StatRow(name, value, value / 100f, columns = columns) }
        }
        s.nextRank?.let { n -> NextRankGoal(n, s.level, s.bestStreak, gameData) }
        // Equal heights, so a two-line label doesn't leave its neighbour shorter.
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(s.streak.toString(), stringResource(R.string.status_tile_streak), RzColors.Warning, Modifier.weight(1f).fillMaxHeight(), RzIcon.FLAME)
            Tile(s.bestStreak.toString(), stringResource(R.string.status_tile_best), RzColors.TextPrimary, Modifier.weight(1f).fillMaxHeight())
        }
        // Equal heights, so a two-line label doesn't leave its neighbour shorter.
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(s.questsCompleted.toString(), stringResource(R.string.status_tile_quests), RzColors.Cyan, Modifier.weight(1f).fillMaxHeight())
            Tile(s.restDaysLeftThisWeek.toString(), stringResource(R.string.status_tile_rest), RzColors.Success, Modifier.weight(1f).fillMaxHeight())
        }
        if (s.dungeonsCleared > 0) Text(stringResource(R.string.status_dungeons, s.dungeonsCleared), color = RzColors.TextMuted)
        SystemWindow(label = stringResource(R.string.status_tracks), emphasis = false) {
            s.tracks.forEach { t ->
                // Track in small caps over the current exercise, the stage on the same baseline, then the ladder.
                // Heard as one line: "Push, Knee push-up, Stage 4 of 8".
                Column(Modifier.fillMaxWidth().padding(bottom = 4.dp).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row {
                        Column(Modifier.weight(1f).alignBy(LastBaseline), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                term("track_${t.track}").uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = RzColors.TextMuted,
                            )
                            Text(exerciseName(t.exerciseId), style = MaterialTheme.typography.titleSmall, color = RzColors.TextPrimary)
                        }
                        Text(
                            stringResource(R.string.status_stage, t.stage + 1, t.stageCount),
                            Modifier.alignBy(LastBaseline),
                            style = MaterialTheme.typography.labelMedium,
                            color = RzColors.TextMuted,
                        )
                    }
                    EnergyBar((t.stage + 1) / t.stageCount.toFloat(), segments = t.stageCount)
                }
            }
        }
        var sharing by remember { mutableStateOf(false) }
        LineButton(stringResource(R.string.share_my_card), { sharing = true }, Modifier.fillMaxWidth())
        if (sharing) {
            val avatar = gameData.avatars.firstOrNull { it.id == p?.avatarId } ?: gameData.avatars.first()
            ShareCardDialog(
                ShareCardData(
                    username = p?.username ?: term("player"),
                    avatar = AvatarSpec(avatar.id, avatar.shape, avatar.palette, avatar.glyph),
                    rank = s.rank,
                    level = s.level,
                    streak = s.streak,
                    titleId = p?.equippedTitleId,
                    xpProgress = if (s.xpForNextLevel == 0) 1f else s.xpIntoLevel / s.xpForNextLevel.toFloat(),
                ),
                onDismiss = { sharing = false },
            )
        }
    }
}

/** The next rank as a goal: how much is done, and a tick per requirement. */
@Composable
private fun NextRankGoal(n: NextRankDto, level: Int, bestStreak: Int, gameData: GameData) {
    // Each goal with how far along it is ("4 / 6"), where the app knows the current value.
    val items = buildList {
        add(Goal(level >= n.minLevel, stringResource(R.string.status_need_level, n.minLevel), stringResource(R.string.status_need_now, level.coerceAtMost(n.minLevel), n.minLevel)))
        if (n.minBestStreak > 0) {
            add(Goal(bestStreak >= n.minBestStreak, stringResource(R.string.status_need_streak, n.minBestStreak), stringResource(R.string.status_need_now, bestStreak.coerceAtMost(n.minBestStreak), n.minBestStreak)))
        }
        n.bests.forEach { b ->
            // As this Challenger can meet it: past the milestone's exercise, or the last one their limitations allow.
            // A track or stage a newer server added is left out: this version can't name its exercise.
            val ex = Track.of(b.track)?.let { gameData.config.stageOrNull(it, b.stage ?: b.minStage) } ?: return@forEach
            add(Goal(b.met, stringResource(R.string.status_need_best, exerciseName(ex.id), amountText(b.amount ?: b.minAmount, ex.unit.name.lowercase(), ex.perSide)), null))
        }
    }
    val met = items.count { it.ok }
    val done = stringResource(R.string.a11y_done)
    SystemWindow(label = stringResource(R.string.status_next_rank, n.rank), emphasis = false) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // The window's label already names the rank.
            RankBadge(runCatching { Rank.valueOf(n.rank) }.getOrDefault(Rank.D), size = 40.dp, progress = if (items.isEmpty()) 1f else met / items.size.toFloat(), contentDescription = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                EnergyBar(if (items.isEmpty()) 1f else met / items.size.toFloat(), segments = items.size.coerceAtLeast(1))
                Text(stringResource(R.string.status_goal_progress, met, items.size), style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted)
            }
        }
        items.forEach { g ->
            // One line per goal, the tick said in words: "Reach level 6, 4 / 6" or "…, done".
            Row(Modifier.semantics(mergeDescendants = true) { if (g.ok) stateDescription = done }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GoalMark(g.ok)
                Text(g.text, color = if (g.ok) RzColors.TextMuted else RzColors.TextPrimary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                if (!g.ok && g.now != null) Text(g.now, color = RzColors.TextMuted, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private data class Goal(val ok: Boolean, val text: String, val now: String?)

/** A checklist circle: empty while a goal is open, green with a tick once it's met. */
@Composable
private fun GoalMark(ok: Boolean) {
    Box(
        Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(if (ok) RzColors.Success.copy(alpha = 0.14f) else Color.Transparent)
            .border(1.5.dp, if (ok) RzColors.Success.copy(alpha = 0.7f) else RzColors.Hairline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (ok) RzIconView(RzIcon.CHECK, RzColors.Success, size = 12.dp)
    }
}

/** A big number with a small label. */
@Composable
private fun Tile(value: String, label: String, color: Color, modifier: Modifier = Modifier, icon: RzIcon? = null) {
    SystemWindow(modifier = modifier, emphasis = false) {
        // Heard as one: "4, Day streak".
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(value, style = MaterialTheme.typography.headlineMedium, color = color)
                icon?.let { RzIconView(it, color, size = 18.dp) }
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
        }
    }
}
