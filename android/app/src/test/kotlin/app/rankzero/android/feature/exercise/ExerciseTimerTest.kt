package app.rankzero.android.feature.exercise

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExerciseTimerTest {
    @Test
    fun `remainingSeconds rounds up partial seconds and clamps at zero`() {
        assertThat(remainingSeconds(endElapsedMs = 10_000L, nowElapsedMs = 10_000L)).isEqualTo(0)
        assertThat(remainingSeconds(endElapsedMs = 10_000L, nowElapsedMs = 12_500L)).isEqualTo(0)
        assertThat(remainingSeconds(endElapsedMs = 10_000L, nowElapsedMs = 9_999L)).isEqualTo(1)
        assertThat(remainingSeconds(endElapsedMs = 10_000L, nowElapsedMs = 9_001L)).isEqualTo(1)
        assertThat(remainingSeconds(endElapsedMs = 10_000L, nowElapsedMs = 9_000L)).isEqualTo(1)
        assertThat(remainingSeconds(endElapsedMs = 10_000L, nowElapsedMs = 8_999L)).isEqualTo(2)
    }

    @Test
    fun `elapsedSeconds combines accumulated and running time and clamps to target`() {
        assertThat(elapsedSeconds(accumulatedMs = 0L, startedElapsedMs = 1_000L, nowElapsedMs = 4_900L, targetSeconds = 60)).isEqualTo(3)
        assertThat(elapsedSeconds(accumulatedMs = 12_400L, startedElapsedMs = 5_000L, nowElapsedMs = 8_600L, targetSeconds = 60)).isEqualTo(16)
        assertThat(elapsedSeconds(accumulatedMs = 58_000L, startedElapsedMs = 1_000L, nowElapsedMs = 9_000L, targetSeconds = 60)).isEqualTo(60)
        assertThat(elapsedSeconds(accumulatedMs = 5_000L, startedElapsedMs = 10_000L, nowElapsedMs = 9_000L, targetSeconds = 60)).isEqualTo(5)
    }
}
