package app.rankzero.android.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GameTextTest {
    @Test
    fun `a missing game string reads as words, never as a raw key`() {
        assertThat(readableKey("daily_checkin")).isEqualTo("Daily checkin")
        assertThat(readableKey("knee_pushup_name")).isEqualTo("Knee pushup")
        assertThat(readableKey("first_step_desc")).isEqualTo("First step")
        assertThat(readableKey("rank")).isEqualTo("Rank")
    }
}
