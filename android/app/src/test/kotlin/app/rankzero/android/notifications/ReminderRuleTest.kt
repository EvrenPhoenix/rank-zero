package app.rankzero.android.notifications

import app.rankzero.core.data.network.QuestDto
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ReminderRuleTest {
    private fun quest(kind: String, completion: Int = 0) =
        QuestDto(id = "q", date = "2026-12-14", kind = kind, dayType = "training", messageKey = "quest_$kind", completion = completion, exercises = emptyList())

    private fun remind(quest: QuestDto?, streakMinPercent: Int = 75) = ReminderScheduler.shouldRemind(quest, streakMinPercent)

    @Test
    fun `reminds while the quest still needs doing for the streak`() {
        assertThat(remind(quest("normal"))).isTrue()
        assertThat(remind(quest("light", completion = 50))).isTrue()
        assertThat(remind(quest("recovery", completion = 74))).isTrue()
        assertThat(remind(quest("slipping"))).isTrue()
    }

    @Test
    fun `stays quiet once the quest counts for the streak`() {
        assertThat(remind(quest("normal", completion = 75))).isFalse()
        assertThat(remind(quest("light", completion = 100))).isFalse()
    }

    @Test
    fun `the line is the game config's, not a fixed number`() {
        assertThat(remind(quest("normal", completion = 75), streakMinPercent = 80)).isTrue()
        assertThat(remind(quest("normal", completion = 60), streakMinPercent = 60)).isFalse()
    }

    @Test
    fun `never on a rest day or a pain day, done or not`() {
        assertThat(remind(quest("rest"))).isFalse()
        assertThat(remind(quest("mobility"))).isFalse()
        assertThat(remind(quest("mobility", completion = 10))).isFalse()
    }

    @Test
    fun `with no quest at all (no plan yet) it still reminds`() {
        assertThat(remind(null)).isTrue()
    }
}
