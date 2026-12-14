package app.rankzero.android.feature.exercise

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AdjustLimitTest {
    @Test
    fun `a set adjusts up to 3 times its prescription`() {
        assertThat(adjustMax(10, timed = false)).isEqualTo(30)
        assertThat(adjustMax(600, timed = true)).isEqualTo(1800)
    }

    @Test
    fun `never past what the server accepts for one set`() {
        assertThat(adjustMax(100, timed = false)).isEqualTo(200)
        assertThat(adjustMax(3600, timed = true)).isEqualTo(7200) // an hour's jog: two hours at most
    }
}
