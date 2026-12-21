package app.rankzero.android.feature.titles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.designsystem.component.OrnamentalTitleFrame
import app.rankzero.core.designsystem.component.TitleFrameSize
import app.rankzero.core.designsystem.component.outline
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
    val failed = _failed.asStateFlow()
    private val _newlyUnlockedIds = MutableStateFlow<Set<String>>(emptySet())
    val newlyUnlockedIds = _newlyUnlockedIds.asStateFlow()
    val me = player.me.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val freshness = Freshness()

    fun loadIfStale() {
        if (freshness.stale()) load()
    }

    fun load() = viewModelScope.launch {
        _failed.value = false
        player.titles()
            .onSuccess { list ->
                _titles.value = list
                freshness.loaded()
                val seen = player.seenTitleIds()
                val unlockedIds = list.filter { it.unlocked }.map { it.id }
                if (seen.isEmpty() && unlockedIds.isNotEmpty()) {
                    // First visit on this device: mark existing unlocked titles seen so only future unlocks sparkle.
                    player.markTitlesSeen(unlockedIds)
                } else {
                    val fresh = unlockedIds.filterNot { it in seen }.toSet()
                    if (fresh.isNotEmpty()) _newlyUnlockedIds.value = fresh
                }
            }
            .onFailure { _failed.value = _titles.value.isEmpty() }
    }

    fun markSheenPlayed(id: String) {
        player.markTitlesSeen(listOf(id))
        _newlyUnlockedIds.value = _newlyUnlockedIds.value - id
    }

    fun equip(id: String?) = viewModelScope.launch { player.equipTitle(id) }
}

@Composable
fun TitlesScreen(vm: TitlesViewModel = hiltViewModel()) {
    val titles by vm.titles.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val newlyUnlocked by vm.newlyUnlockedIds.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(Unit) { vm.loadIfStale() }
    OnReturn(vm::loadIfStale)
    LaunchedEffect(newlyUnlocked) {
        if (newlyUnlocked.isNotEmpty()) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    TitlesContent(
        titles = titles,
        equipped = me?.profile?.equippedTitleId,
        failed = failed,
        onRetry = { vm.load() },
        onEquip = { vm.equip(it) },
        username = me?.profile?.username ?: me?.username ?: term("player"),
        rank = me?.status?.rank ?: "F",
        newlyUnlockedIds = newlyUnlocked,
        onSheenPlayed = vm::markSheenPlayed,
    )
}

/**
 * Minimalist collectible Titles screen:
 * - Titles heading + "X of Y unlocked" count
 * - Circular ⓘ Title Guide button in the top-right corner
 * - Two-column scrollable grid of individually crafted ornamental frames
 * - Equipped title pinned first with a delicate cyan underline
 *
 * Screenshot tests render this directly from plain state.
 */
@Composable
internal fun TitlesContent(
    titles: List<TitleDto>,
    equipped: String?,
    failed: Boolean,
    onRetry: () -> Unit,
    onEquip: (String?) -> Unit,
    username: String = "Challenger",
    rank: String = "F",
    newlyUnlockedIds: Set<String> = emptySet(),
    onSheenPlayed: (String) -> Unit = {},
) {
    var selectedTitle by remember { mutableStateOf<TitleDto?>(null) }
    var showGuide by remember { mutableStateOf(false) }

    val sorted = remember(titles, equipped) { sortTitlesForGrid(titles, equipped) }
    val unlocked = remember(titles) { titles.count { it.unlocked } }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 104.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item(span = { GridItemSpan(2) }, key = "header") {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ScreenHeader(
                    title = term("titles"),
                    subtitle = if (titles.isEmpty()) null else stringResource(R.string.titles_progress, unlocked, titles.size),
                    modifier = Modifier.weight(1f),
                )
                val guideDesc = stringResource(R.string.titles_guide_desc)
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = titles.isNotEmpty(), role = Role.Button, onClick = { showGuide = true })
                        .semantics { contentDescription = guideDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .background(RzColors.Panel, CircleShape)
                            .outline(CircleShape, RzColors.Hairline),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "i",
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            color = if (titles.isNotEmpty()) RzColors.TextPrimary else RzColors.TextFaint,
                        )
                    }
                }
            }
        }

        when {
            titles.isEmpty() && failed -> item(span = { GridItemSpan(2) }, key = "error") {
                NoSignal(onRetry = onRetry)
            }
            titles.isEmpty() -> item(span = { GridItemSpan(2) }, key = "loading") {
                Loading()
            }
            else -> {
                if (unlocked == 0) {
                    item(span = { GridItemSpan(2) }, key = "hint") {
                        Text(
                            stringResource(R.string.titles_none_yet),
                            style = MaterialTheme.typography.bodySmall,
                            color = RzColors.TextMuted,
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }

                items(sorted, key = { it.id }) { t ->
                    val isEquipped = t.unlocked && equipped == t.id
                    val name = titleName(t.id)
                    val rarityText = rarityLabel(t.rarity)
                    val statusText = when {
                        isEquipped -> stringResource(R.string.titles_equipped)
                        t.unlocked -> stringResource(R.string.titles_unlocked)
                        else -> stringResource(R.string.titles_locked)
                    }
                    // Comfortable invisible touch target around compact frame (no visible box/card).
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClick = { selectedTitle = t },
                            )
                            .semantics(mergeDescendants = true) {
                                stateDescription = "$rarityText, $statusText"
                            },
                    ) {
                        Box(Modifier.align(Alignment.Center)) {
                            OrnamentalTitleFrame(
                                name = name,
                                rarity = t.rarity,
                                frameId = t.frame,
                                unlocked = t.unlocked,
                                equipped = isEquipped,
                                showEquippedUnderline = false,
                                size = TitleFrameSize.GRID,
                                playSheen = t.id in newlyUnlockedIds,
                                onSheenFinished = { onSheenPlayed(t.id) },
                            )
                        }
                        if (isEquipped) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 2.dp)
                                    .size(width = 30.dp, height = 2.dp)
                                    .background(RzColors.Cyan, CircleShape),
                            )
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(2) }, key = "bottom_spacer") {
            Spacer(Modifier.height(4.dp))
        }
    }

    selectedTitle?.let { current ->
        TitleDetailBottomSheet(
            title = current,
            isEquipped = current.unlocked && equipped == current.id,
            username = username,
            rank = rank,
            onEquip = onEquip,
            onDismiss = { selectedTitle = null },
        )
    }

    if (showGuide) {
        TitleGuideDialog(
            titles = titles,
            equippedId = equipped,
            onSelectTitle = { t ->
                showGuide = false
                selectedTitle = t
            },
            onDismiss = { showGuide = false },
        )
    }
}
