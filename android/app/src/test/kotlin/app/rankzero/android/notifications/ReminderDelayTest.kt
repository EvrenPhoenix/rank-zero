package app.rankzero.android.notifications

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderDelayTest {
    private val newYork = ZoneId.of("America/New_York")
    private fun at(local: String) = LocalDateTime.parse(local).atZone(newYork)
    private fun delay(time: String, now: ZonedDateTime) = ReminderScheduler.delayUntil(LocalTime.parse(time), now)
    private fun firesAt(time: String, now: ZonedDateTime) = now.plus(delay(time, now)).toLocalTime()

    @Test
    fun `later today, or tomorrow once the time has come`() {
        assertThat(delay("18:30", at("2026-12-13T08:00"))).isEqualTo(Duration.ofMinutes(10 * 60 + 30))
        assertThat(delay("18:30", at("2026-12-13T18:30"))).isEqualTo(Duration.ofHours(24))
        assertThat(delay("18:30", at("2026-12-13T20:00"))).isEqualTo(Duration.ofMinutes(22 * 60 + 30))
    }

    @Test
    fun `when the clocks go forward the wait is an hour shorter and the reminder keeps its time`() {
        val now = at("2026-03-08T01:00") // 02:00 becomes 03:00 in New York that night
        assertThat(delay("18:30", now)).isEqualTo(Duration.ofMinutes(16 * 60 + 30))
        assertThat(firesAt("18:30", now)).isEqualTo(LocalTime.of(18, 30))
    }

    @Test
    fun `when the clocks go back the wait is an hour longer and the reminder keeps its time`() {
        val now = at("2026-11-01T00:30") // 02:00 becomes 01:00 in New York that night
        assertThat(delay("18:30", now)).isEqualTo(Duration.ofHours(19))
        assertThat(firesAt("18:30", now)).isEqualTo(LocalTime.of(18, 30))
    }

    @Test
    fun `a time the clocks skip comes just after the change, and midnight work runs just after midnight`() {
        assertThat(firesAt("02:30", at("2026-03-08T01:00"))).isEqualTo(LocalTime.of(3, 30))
        assertThat(firesAt("00:01", at("2026-11-01T23:59"))).isEqualTo(LocalTime.of(0, 1))
    }

    @Test
    fun `firing slightly early schedules tomorrow instead of repeating today`() {
        val minDelay = Duration.ofMinutes(5)
        assertThat(ReminderScheduler.delayUntil(LocalTime.of(18, 0), at("2026-12-13T17:59"), minDelay))
            .isEqualTo(Duration.ofHours(24).plusMinutes(1))
        assertThat(ReminderScheduler.delayUntil(LocalTime.of(0, 1), at("2026-12-13T00:00"), minDelay))
            .isEqualTo(Duration.ofHours(24).plusMinutes(1))
    }

    @Test
    fun `parses valid reminder times and ignores malformed values`() {
        assertThat(ReminderScheduler.parseReminderTime("05:00")).isEqualTo(LocalTime.of(5, 0))
        assertThat(ReminderScheduler.parseReminderTime("22:30")).isEqualTo(LocalTime.of(22, 30))
        assertThat(ReminderScheduler.parseReminderTime(null)).isNull()
        assertThat(ReminderScheduler.parseReminderTime("bad")).isNull()
        assertThat(ReminderScheduler.parseReminderTime("25:00")).isNull()
        assertThat(ReminderScheduler.parseReminderTime("18:99")).isNull()
    }
}
