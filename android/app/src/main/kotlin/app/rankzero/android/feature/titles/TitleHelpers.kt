package app.rankzero.android.feature.titles

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.rankzero.android.R
import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.network.TitleProgressDto
import app.rankzero.core.designsystem.component.TitleRarities
import java.text.DateFormat
import java.util.Date
import java.util.Locale

enum class TitleStatusFilter(val labelRes: Int) {
    ALL(R.string.titles_filter_all),
    UNLOCKED(R.string.titles_unlocked),
    LOCKED(R.string.titles_locked),
    IN_PROGRESS(R.string.titles_in_progress),
}

enum class TitleSort(val labelRes: Int) {
    DEFAULT(R.string.titles_sort_default),
    PROGRESS(R.string.titles_sort_progress),
    RARITY(R.string.titles_sort_rarity),
    NAME(R.string.titles_sort_name),
    RECENT(R.string.titles_sort_recent),
}

fun TitleProgressDto.fraction(): Float = if (target <= 0) 0f else (current.toFloat() / target).coerceIn(0f, 1f)

@Composable
fun rarityLabel(rarity: String): String = when (rarity.lowercase()) {
    "common" -> stringResource(R.string.titles_rarity_common)
    "uncommon" -> stringResource(R.string.titles_rarity_uncommon)
    "rare" -> stringResource(R.string.titles_rarity_rare)
    "epic" -> stringResource(R.string.titles_rarity_epic)
    "legendary" -> stringResource(R.string.titles_rarity_legendary)
    "mythic" -> stringResource(R.string.titles_rarity_mythic)
    "unique" -> stringResource(R.string.titles_rarity_unique)
    else -> stringResource(R.string.titles_rarity_common)
}

@Composable
fun categoryLabel(category: String): String = when (category.lowercase()) {
    "beginner", "first" -> stringResource(R.string.titles_cat_beginner)
    "discipline", "streak" -> stringResource(R.string.titles_cat_discipline)
    "physical" -> stringResource(R.string.titles_cat_physical)
    "quests" -> stringResource(R.string.titles_cat_quests)
    "recovery", "fun" -> stringResource(R.string.titles_cat_recovery)
    "rank" -> stringResource(R.string.titles_cat_rank)
    "dedication", "party" -> stringResource(R.string.titles_cat_dedication)
    "exceptional" -> stringResource(R.string.titles_cat_exceptional)
    else -> category.replaceFirstChar { it.uppercaseChar() }
}

fun formatUnlockedDate(epochMs: Long, locale: Locale = Locale.UK): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(epochMs))

/**
 * Main Titles grid order: equipped title first, then unlocked titles by rarity tier descending,
 * then locked titles by progress descending (closest wins first), preserving config order on ties.
 */
fun sortTitlesForGrid(titles: List<TitleDto>, equippedId: String?): List<TitleDto> =
    titles.sortedWith(
        compareByDescending<TitleDto> { it.unlocked && it.id == equippedId }
            .thenByDescending { it.unlocked }
            .thenByDescending { if (it.unlocked) TitleRarities.of(it.rarity).tier else -1 }
            .thenByDescending { if (!it.unlocked) it.progress?.fraction() ?: -1f else -1f },
    )

/** Kept for existing unit tests / callers. */
internal fun sortTitles(titles: List<TitleDto>): List<TitleDto> =
    titles.sortedWith(compareByDescending<TitleDto> { it.unlocked }.thenByDescending { it.progress?.fraction() ?: -1f })

/** Pure filter + sort pipeline for the Title Guide (easy to unit-test). */
fun filterAndSortGuideTitles(
    titles: List<TitleDto>,
    equippedId: String?,
    query: String,
    status: TitleStatusFilter,
    rarity: String?,
    category: String?,
    sort: TitleSort,
    nameLookup: (TitleDto) -> String,
    descLookup: (TitleDto) -> String,
): List<TitleDto> {
    val q = query.trim().lowercase(Locale.ROOT)
    val filtered = titles.filter { t ->
        val p = t.progress
        val statusOk = when (status) {
            TitleStatusFilter.ALL -> true
            TitleStatusFilter.UNLOCKED -> t.unlocked
            TitleStatusFilter.LOCKED -> !t.unlocked
            TitleStatusFilter.IN_PROGRESS -> !t.unlocked && p != null && p.current > 0
        }
        val rarityOk = rarity == null || t.rarity.equals(rarity, ignoreCase = true)
        val categoryOk = category == null || t.category.equals(category, ignoreCase = true)
        val queryOk = q.isEmpty() ||
            nameLookup(t).lowercase(Locale.ROOT).contains(q) ||
            descLookup(t).lowercase(Locale.ROOT).contains(q) ||
            t.rarity.lowercase(Locale.ROOT).contains(q) ||
            t.category.lowercase(Locale.ROOT).contains(q) ||
            t.requirement.lowercase(Locale.ROOT).contains(q)
        statusOk && rarityOk && categoryOk && queryOk
    }
    return when (sort) {
        TitleSort.DEFAULT -> sortTitlesForGrid(filtered, equippedId)
        TitleSort.PROGRESS -> filtered.sortedWith(
            compareByDescending<TitleDto> { it.unlocked }
                .thenByDescending { it.progress?.fraction() ?: -1f }
                .thenBy { nameLookup(it).lowercase(Locale.ROOT) },
        )
        TitleSort.RARITY -> filtered.sortedWith(
            compareByDescending<TitleDto> { TitleRarities.of(it.rarity).tier }
                .thenByDescending { it.unlocked }
                .thenBy { nameLookup(it).lowercase(Locale.ROOT) },
        )
        TitleSort.NAME -> filtered.sortedBy { nameLookup(it).lowercase(Locale.ROOT) }
        TitleSort.RECENT -> filtered.sortedWith(
            compareByDescending<TitleDto> { it.unlockedAt ?: Long.MIN_VALUE }
                .thenByDescending { it.unlocked }
                .thenBy { nameLookup(it).lowercase(Locale.ROOT) },
        )
    }
}
