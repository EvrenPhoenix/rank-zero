package app.rankzero.android.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class FreshnessTest {
    private var now = 0L
    private var day = LocalDate.of(2026, 12, 13)
    private val freshness = Freshness(maxAgeMs = 1_000, elapsedMs = { now }, today = { day })

    @Test
    fun `never loaded counts as stale, so a failed load is tried again on return`() {
        assertThat(freshness.stale()).isTrue()
    }

    @Test
    fun `a load stays fresh until it is older than the limit`() {
        freshness.loaded()
        now = 999
        assertThat(freshness.stale()).isFalse()
        now = 1_000
        assertThat(freshness.stale()).isTrue()
    }

    @Test
    fun `a new day is stale however recent the load`() {
        freshness.loaded()
        day = day.plusDays(1)
        now = 1
        assertThat(freshness.stale()).isTrue()
        freshness.loaded()
        assertThat(freshness.stale()).isFalse()
    }
}
