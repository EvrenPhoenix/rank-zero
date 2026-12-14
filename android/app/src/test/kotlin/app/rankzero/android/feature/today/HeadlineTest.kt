package app.rankzero.android.feature.today

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HeadlineTest {
    @Test fun `a quest under way keeps its own line`() {
        assertThat(headlineKey("quest_normal", complete = false)).isEqualTo("quest_normal")
        assertThat(headlineKey("quest_recovery", complete = false)).isEqualTo("quest_recovery")
    }

    @Test fun `a done quest says it's done, not that it's ready`() {
        assertThat(headlineKey("quest_normal", complete = true)).isEqualTo("quest_complete")
        assertThat(headlineKey("quest_light", complete = true)).isEqualTo("quest_complete")
        assertThat(headlineKey("slipping_short_quest", complete = true)).isEqualTo("quest_complete")
    }

    @Test fun `a pain day keeps its advice when done`() {
        assertThat(headlineKey("quest_pain", complete = true)).isEqualTo("quest_pain")
        assertThat(headlineKey("quest_pain_persistent", complete = true)).isEqualTo("quest_pain_persistent")
    }
}
