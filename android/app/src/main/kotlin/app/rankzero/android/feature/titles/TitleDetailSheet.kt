package app.rankzero.android.feature.titles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.android.R
import app.rankzero.android.ui.titleDesc
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.designsystem.component.EnergyBar
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.OrnamentalTitleFrame
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.TitleFrameSize
import app.rankzero.core.designsystem.component.TitleRarities
import app.rankzero.core.designsystem.component.outline
import app.rankzero.core.designsystem.component.selectedFill
import app.rankzero.core.designsystem.theme.RzColors
import app.rankzero.core.designsystem.component.Rank

/** Smoothly animated bottom sheet inspecting a single title, with live username preview and Equip/Unequip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TitleDetailBottomSheet(
    title: TitleDto,
    isEquipped: Boolean,
    username: String,
    rank: String,
    onEquip: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = RzColors.Abyss,
        contentColor = RzColors.TextPrimary,
        scrimColor = RzColors.Void.copy(alpha = 0.72f),
    ) {
        TitleDetailContent(
            title = title,
            isEquipped = isEquipped,
            username = username,
            rank = rank,
            onEquip = onEquip,
            onDismiss = onDismiss,
        )
    }
}

/** Stateless body of [TitleDetailBottomSheet] so screenshot tests can render it directly. */
@Composable
internal fun TitleDetailContent(
    title: TitleDto,
    isEquipped: Boolean,
    username: String,
    rank: String,
    onEquip: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val name = titleName(title.id)
    val desc = titleDesc(title.id)
    val palette = TitleRarities.paletteFor(title.rarity, title.frame, title.unlocked)
    val rarityColor = TitleRarities.of(title.rarity).primary
    val tagShape = RoundedCornerShape(8.dp)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 6.dp, bottom = 24.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Hero preview of the ornamental frame
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
            OrnamentalTitleFrame(
                name = name,
                rarity = title.rarity,
                frameId = title.frame,
                unlocked = title.unlocked,
                equipped = isEquipped,
                showEquippedUnderline = isEquipped,
                size = TitleFrameSize.PREVIEW,
                playSheen = title.unlocked,
            )
        }

        // Rarity, category, and ownership pills
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.selectedFill(tagShape, rarityColor).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    rarityLabel(title.rarity).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp, fontWeight = FontWeight.SemiBold),
                    color = rarityColor,
                )
            }
            Box(
                Modifier.outline(tagShape, RzColors.Hairline).padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    categoryLabel(title.category),
                    style = MaterialTheme.typography.labelSmall,
                    color = RzColors.TextMuted,
                )
            }
            if (isEquipped && title.unlocked) {
                Row(
                    Modifier.selectedFill(tagShape, RzColors.Cyan).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RzIconView(RzIcon.CHECK, RzColors.Cyan, size = 12.dp)
                    Text(stringResource(R.string.titles_equipped), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
                }
            } else if (!title.unlocked) {
                Row(
                    Modifier.outline(tagShape, RzColors.Line).padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RzIconView(RzIcon.LOCK, RzColors.TextFaint, size = 11.dp)
                    Text(stringResource(R.string.titles_locked), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
                }
            }
        }

        // Description
        Text(
            desc,
            style = MaterialTheme.typography.bodyLarge,
            color = if (title.unlocked) RzColors.TextPrimary else RzColors.TextMuted,
        )

        // Unlock details panel
        SystemWindow(contentPadding = 16.dp, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.titles_detail_requirement).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                    color = RzColors.SoftCyan,
                )
                Text(
                    title.requirement.ifBlank { desc },
                    style = MaterialTheme.typography.bodyMedium,
                    color = RzColors.TextPrimary,
                )

                if (title.howTo.isNotBlank()) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(RzColors.Line))
                    Text(
                        stringResource(R.string.titles_detail_how_to).uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                        color = RzColors.TextFaint,
                    )
                    Text(title.howTo, style = MaterialTheme.typography.bodySmall, color = RzColors.TextMuted)
                }

                if (title.unlocked && title.unlockedAt != null) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(RzColors.Line))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RzIconView(RzIcon.CHECK, RzColors.Success, size = 15.dp)
                        Text(
                            stringResource(R.string.titles_detail_unlocked_on, formatUnlockedDate(title.unlockedAt!!)),
                            style = MaterialTheme.typography.labelMedium,
                            color = RzColors.Success,
                        )
                    }
                } else if (!title.unlocked && title.progress != null) {
                    val p = title.progress!!
                    val remaining = (p.target - p.current).coerceAtLeast(0)
                    Box(Modifier.fillMaxWidth().height(1.dp).background(RzColors.Line))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.titles_detail_progress),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = RzColors.TextMuted,
                        )
                        Text(
                            "${stringResource(R.string.titles_progress_count, p.current, p.target)} · ${stringResource(R.string.titles_remaining, remaining)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = RzColors.SoftCyan,
                        )
                    }
                    EnergyBar(p.fraction(), Modifier.fillMaxWidth())
                } else if (!title.unlocked) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(RzColors.Line))
                    Text(
                        stringResource(R.string.titles_detail_one_off),
                        style = MaterialTheme.typography.labelMedium,
                        color = RzColors.TextFaint,
                    )
                }
            }
        }

        // Live preview beneath username
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.titles_detail_preview).uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = RzColors.TextFaint,
            )
            SystemWindow(contentPadding = 14.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            username,
                            style = MaterialTheme.typography.titleMedium,
                            color = RzColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        OrnamentalTitleFrame(
                            name = name,
                            rarity = title.rarity,
                            frameId = title.frame,
                            unlocked = title.unlocked,
                            size = TitleFrameSize.INLINE,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    RankBadge(runCatching { Rank.valueOf(rank) }.getOrDefault(Rank.F), size = 40.dp, progress = 0.65f)
                }
            }
        }

        // Action button
        when {
            isEquipped && title.unlocked -> LineButton(
                text = stringResource(R.string.titles_unequip),
                onClick = { onEquip(null); onDismiss() },
                modifier = Modifier.fillMaxWidth(),
            )
            title.unlocked -> GlowButton(
                text = stringResource(R.string.titles_equip),
                onClick = { onEquip(title.id); onDismiss() },
                modifier = Modifier.fillMaxWidth(),
            )
            else -> Text(
                stringResource(R.string.titles_detail_locked_hint),
                style = MaterialTheme.typography.bodySmall,
                color = RzColors.TextFaint,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}
