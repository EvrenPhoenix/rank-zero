package app.rankzero.android.feature.titles

import app.rankzero.core.data.network.TitleDto
import app.rankzero.core.data.network.TitleProgressDto
import app.rankzero.core.designsystem.component.frameIdForTitle
import app.rankzero.core.designsystem.component.rarityForTitle
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TitlesTest {
    private val sampleTitles = listOf(
        TitleDto("first_step", "beginner", "common", true, null, frame = "stepped_edge", unlockedAt = 100L, requirement = "Complete 1 daily quest."),
        TitleDto("unbroken", "discipline", "legendary", true, null, frame = "unbroken_loop", unlockedAt = 300L, requirement = "Maintain a 100-day streak."),
        TitleDto("wall_breaker", "physical", "common", true, null, frame = "angular_diamond", unlockedAt = 200L, requirement = "Reach Push stage 1."),
        TitleDto("iron_will", "discipline", "epic", false, TitleProgressDto(30, 60), frame = "reinforced_corner", requirement = "Maintain a 60-day streak."),
        TitleDto("spark_3", "beginner", "common", false, TitleProgressDto(2, 3), frame = "four_stars", requirement = "Maintain a 3-day streak."),
        TitleDto("eternal_flame", "discipline", "mythic", false, TitleProgressDto(0, 365), frame = "radiant_crown", requirement = "Maintain a 365-day streak."),
    )

    private val names = mapOf(
        "first_step" to "First Step",
        "unbroken" to "Unbroken",
        "wall_breaker" to "Wall Breaker",
        "iron_will" to "Iron Will",
        "spark_3" to "Spark",
        "eternal_flame" to "Eternal Flame",
    )

    @Test fun gridSortPinsEquippedFirstThenRarityDescThenProgressDesc() {
        val sorted = sortTitlesForGrid(sampleTitles, equippedId = "first_step")
        assertThat(sorted.map { it.id }).containsExactly(
            "first_step", // equipped first despite common rarity
            "unbroken", // legendary unlocked
            "wall_breaker", // common unlocked
            "spark_3", // 2/3 = 66%
            "iron_will", // 30/60 = 50%
            "eternal_flame", // 0/365 = 0%
        ).inOrder()
    }

    @Test fun guideFiltersByStatusRarityCategoryAndQuery() {
        val inProgress = filterAndSortGuideTitles(
            titles = sampleTitles,
            equippedId = "first_step",
            query = "",
            status = TitleStatusFilter.IN_PROGRESS,
            rarity = null,
            category = null,
            sort = TitleSort.PROGRESS,
            nameLookup = { names[it.id].orEmpty() },
            descLookup = { "" },
        )
        assertThat(inProgress.map { it.id }).containsExactly("spark_3", "iron_will").inOrder()

        val searched = filterAndSortGuideTitles(
            titles = sampleTitles,
            equippedId = "first_step",
            query = "breaker",
            status = TitleStatusFilter.ALL,
            rarity = null,
            category = null,
            sort = TitleSort.DEFAULT,
            nameLookup = { names[it.id].orEmpty() },
            descLookup = { "" },
        )
        assertThat(searched.map { it.id }).containsExactly("wall_breaker")

        val discipline = filterAndSortGuideTitles(
            titles = sampleTitles,
            equippedId = "first_step",
            query = "",
            status = TitleStatusFilter.ALL,
            rarity = "legendary",
            category = "discipline",
            sort = TitleSort.RARITY,
            nameLookup = { names[it.id].orEmpty() },
            descLookup = { "" },
        )
        assertThat(discipline.map { it.id }).containsExactly("unbroken")
    }

    @Test fun guideSortsByRarityNameAndRecent() {
        val byRarity = filterAndSortGuideTitles(sampleTitles, null, "", TitleStatusFilter.ALL, null, null, TitleSort.RARITY, { names[it.id].orEmpty() }, { "" })
        assertThat(byRarity.first().id).isEqualTo("eternal_flame")

        val byName = filterAndSortGuideTitles(sampleTitles, null, "", TitleStatusFilter.ALL, null, null, TitleSort.NAME, { names[it.id].orEmpty() }, { "" })
        assertThat(byName.first().id).isEqualTo("eternal_flame")
        assertThat(byName.last().id).isEqualTo("wall_breaker")

        val byRecent = filterAndSortGuideTitles(sampleTitles, null, "", TitleStatusFilter.UNLOCKED, null, null, TitleSort.RECENT, { names[it.id].orEmpty() }, { "" })
        assertThat(byRecent.map { it.id }).containsExactly("unbroken", "wall_breaker", "first_step").inOrder()
    }

    @Test fun canonicalMappingsResolveKnownTitles() {
        assertThat(frameIdForTitle("wall_breaker")).isEqualTo("angular_diamond")
        assertThat(frameIdForTitle("second_wind")).isEqualTo("laurel_branches")
        assertThat(frameIdForTitle("unbroken")).isEqualTo("unbroken_loop")
        assertThat(rarityForTitle("eternal_flame")).isEqualTo("mythic")
        assertThat(rarityForTitle("absolute")).isEqualTo("unique")
    }
}
