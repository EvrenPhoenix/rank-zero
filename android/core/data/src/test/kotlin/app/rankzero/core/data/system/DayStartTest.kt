package app.rankzero.core.data.system

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class DayStartTest {
    private val dec13 = LocalDate.of(2026, 12, 13)

    @Test
    fun `asks before the first Yes`() {
        assertThat(needsDayStart(null, dec13)).isTrue()
    }

    @Test
    fun `asks once per day`() {
        assertThat(needsDayStart(dec13, dec13)).isFalse()
        assertThat(needsDayStart(dec13, dec13.plusDays(1))).isTrue()
        assertThat(needsDayStart(dec13.minusDays(30), dec13)).isTrue()
    }

    @Test
    fun `a date that goes back (time zone change) does not ask again`() {
        assertThat(needsDayStart(dec13, dec13.minusDays(1))).isFalse()
    }

    @Test
    fun `the later day wins`() {
        assertThat(laterDay(null, dec13)).isEqualTo(dec13)
        assertThat(laterDay(dec13, null)).isEqualTo(dec13)
        assertThat(laterDay(dec13, dec13.minusDays(1))).isEqualTo(dec13)
        assertThat(laterDay(null, null)).isNull()
    }
}
