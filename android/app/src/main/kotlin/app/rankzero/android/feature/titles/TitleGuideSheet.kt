package app.rankzero.android.feature.titles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.rankzero.android.R
import app.rankzero.android.ui.titleDesc
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.OrnamentalTitleFrame
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.TitleFrameSize
import app.rankzero.core.designsystem.component.TitleRarities
import app.rankzero.core.designsystem.component.outline
import app.rankzero.core.designsystem.component.selectedFill
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.theme.RzColors

/** Full-screen modal Title Guide opened by the circular ⓘ button on the Titles screen. */
@Composable
fun TitleGuideDialog(
    titles: List<TitleDto>,
    equippedId: String?,
    onSelectTitle: (TitleDto) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        TitleGuideContent(
            titles = titles,
            equippedId = equippedId,
            onSelectTitle = onSelectTitle,
            onDismiss = onDismiss,
        )
    }
}

/** Stateless Title Guide content (searchable, filterable by status/rarity/category, sortable). */
@Composable
internal fun TitleGuideContent(
    titles: List<TitleDto>,
    equippedId: String?,
    onSelectTitle: (TitleDto) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(TitleStatusFilter.ALL) }
    var rarityFilter by remember { mutableStateOf<String?>(null) }
    var categoryFilter by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(TitleSort.DEFAULT) }

    val names = titles.associateWith { titleName(it.id) }
    val descs = titles.associateWith { titleDesc(it.id) }
    val categories = remember(titles) { titles.map { it.category }.distinct() }
    val filtered = remember(titles, equippedId, query, statusFilter, rarityFilter, categoryFilter, sort, names, descs) {
        filterAndSortGuideTitles(
            titles = titles,
            equippedId = equippedId,
            query = query,
            status = statusFilter,
            rarity = rarityFilter,
            category = categoryFilter,
            sort = sort,
            nameLookup = { names[it].orEmpty() },
            descLookup = { descs[it].orEmpty() },
        )
    }
    val hasActiveFilters = query.isNotBlank() || statusFilter != TitleStatusFilter.ALL || rarityFilter != null || categoryFilter != null

    Column(
        Modifier
            .fillMaxSize()
            .systemBackdrop()
            .safeDrawingPadding(),
    ) {
        // Header row
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.titles_guide_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = RzColors.TextPrimary,
                )
                Text(
                    stringResource(R.string.titles_progress, titles.count { it.unlocked }, titles.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = RzColors.TextMuted,
                )
            }
            val closeDesc = stringResource(R.string.action_close)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = closeDesc },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .background(RzColors.PanelHigh, CircleShape)
                        .outline(CircleShape, RzColors.Hairline),
                    contentAlignment = Alignment.Center,
                ) {
                    RzIconView(RzIcon.CROSS, RzColors.TextPrimary, size = 16.dp)
                }
            }
        }

        // Search input
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.titles_guide_search), color = RzColors.TextFaint) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = RzColors.Cyan,
                unfocusedBorderColor = RzColors.Hairline,
                focusedTextColor = RzColors.TextPrimary,
                unfocusedTextColor = RzColors.TextPrimary,
                cursorColor = RzColors.Cyan,
                focusedContainerColor = RzColors.Panel,
                unfocusedContainerColor = RzColors.Panel,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(10.dp))

        // Filter & Sort chip strips
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TitleStatusFilter.entries.forEach { sf ->
                GuideChip(
                    label = stringResource(sf.labelRes),
                    selected = statusFilter == sf,
                    accent = RzColors.Cyan,
                    onClick = { statusFilter = sf },
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GuideChip(
                label = stringResource(R.string.titles_filter_all),
                selected = rarityFilter == null,
                accent = RzColors.TextPrimary,
                onClick = { rarityFilter = null },
            )
            TitleRarities.ordered.forEach { rp ->
                GuideChip(
                    label = rarityLabel(rp.id),
                    selected = rarityFilter == rp.id,
                    accent = rp.primary,
                    onClick = { rarityFilter = if (rarityFilter == rp.id) null else rp.id },
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GuideChip(
                label = stringResource(R.string.titles_filter_all),
                selected = categoryFilter == null,
                accent = RzColors.SoftCyan,
                onClick = { categoryFilter = null },
            )
            categories.forEach { cat ->
                GuideChip(
                    label = categoryLabel(cat),
                    selected = categoryFilter == cat,
                    accent = RzColors.SoftCyan,
                    onClick = { categoryFilter = if (categoryFilter == cat) null else cat },
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "SORT",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                color = RzColors.TextFaint,
            )
            TitleSort.entries.forEach { s ->
                GuideChip(
                    label = stringResource(s.labelRes),
                    selected = sort == s,
                    accent = RzColors.Azure,
                    onClick = { sort = s },
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.titles_guide_empty), color = RzColors.TextMuted, style = MaterialTheme.typography.bodyMedium)
                if (hasActiveFilters) {
                    TextButton(onClick = {
                        query = ""
                        statusFilter = TitleStatusFilter.ALL
                        rarityFilter = null
                        categoryFilter = null
                    }) {
                        Text(stringResource(R.string.titles_guide_clear_filters), color = RzColors.Cyan)
                    }
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(filtered, key = { it.id }) { t ->
                    GuideTitleEntry(
                        title = t,
                        isEquipped = t.unlocked && equippedId == t.id,
                        onClick = { onSelectTitle(t) },
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun GuideChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier
            .then(
                if (selected) Modifier.selectedFill(shape, accent)
                else Modifier.background(RzColors.Panel, shape).outline(shape, RzColors.Line),
            )
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) accent else RzColors.TextMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun GuideTitleEntry(
    title: TitleDto,
    isEquipped: Boolean,
    onClick: () -> Unit,
) {
    val rarityColor = TitleRarities.of(title.rarity).primary
    val name = titleName(title.id)
    val desc = titleDesc(title.id)
    SystemWindow(
        emphasis = isEquipped,
        contentPadding = 14.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(116.dp), contentAlignment = Alignment.Center) {
                OrnamentalTitleFrame(
                    name = name,
                    rarity = title.rarity,
                    frameId = title.frame,
                    unlocked = title.unlocked,
                    equipped = isEquipped,
                    showEquippedUnderline = isEquipped,
                    size = TitleFrameSize.GUIDE,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        rarityLabel(title.rarity).uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
                        color = if (title.unlocked) rarityColor else rarityColor.copy(alpha = 0.6f),
                    )
                    Text("·", color = RzColors.TextFaint, style = MaterialTheme.typography.labelSmall)
                    Text(categoryLabel(title.category), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
                }
                Text(name, style = MaterialTheme.typography.titleSmall, color = if (title.unlocked) RzColors.TextPrimary else RzColors.TextMuted)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = if (title.unlocked) RzColors.TextMuted else RzColors.TextFaint)
            }
        }

        if (title.requirement.isNotBlank()) {
            Text(
                title.requirement,
                style = MaterialTheme.typography.bodySmall,
                color = RzColors.SoftCyan.copy(alpha = if (title.unlocked) 0.9f else 0.72f),
            )
        }
        if (title.howTo.isNotBlank() && !title.unlocked) {
            Text(
                title.howTo,
                style = MaterialTheme.typography.labelSmall,
                color = RzColors.TextFaint,
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                isEquipped -> {
                    RzIconView(RzIcon.CHECK, RzColors.Cyan, size = 13.dp)
                    Text(
                        stringResource(R.string.titles_equipped),
                        style = MaterialTheme.typography.labelSmall,
                        color = RzColors.Cyan,
                    )
                    title.unlockedAt?.let {
                        Text("· ${formatUnlockedDate(it)}", style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
                    }
                }
                title.unlocked -> {
                    RzIconView(RzIcon.CHECK, RzColors.Success, size = 13.dp)
                    Text(
                        title.unlockedAt?.let { stringResource(R.string.titles_detail_unlocked_on, formatUnlockedDate(it)) }
                            ?: stringResource(R.string.titles_unlocked),
                        style = MaterialTheme.typography.labelSmall,
                        color = RzColors.Success,
                    )
                }
                title.progress != null -> {
                    val p = title.progress!!
                    val remaining = (p.target - p.current).coerceAtLeast(0)
                    EnergyBar(p.fraction(), Modifier.weight(1f))
                    Text(
                        "${stringResource(R.string.titles_progress_count, p.current, p.target)} (${stringResource(R.string.titles_remaining, remaining)})",
                        style = MaterialTheme.typography.labelSmall,
                        color = RzColors.TextMuted,
                    )
                }
                else -> {
                    RzIconView(RzIcon.LOCK, RzColors.TextFaint, size = 11.dp)
                    Text(stringResource(R.string.titles_locked), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
                }
            }
        }
    }
}
