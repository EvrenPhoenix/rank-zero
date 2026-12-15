package app.rankzero.core.data.sync

import androidx.work.WorkInfo.State.BLOCKED
import androidx.work.WorkInfo.State.CANCELLED
import androidx.work.WorkInfo.State.ENQUEUED
import androidx.work.WorkInfo.State.RUNNING
import androidx.work.WorkInfo.State.SUCCEEDED
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BackedOffTest {
    @Test
    fun `a sync waiting after a failure is restarted, with taps appended behind it`() {
        assertThat(backedOff(listOf(ENQUEUED to 3))).isTrue()
        assertThat(backedOff(listOf(SUCCEEDED to 0, ENQUEUED to 5, BLOCKED to 0, BLOCKED to 0))).isTrue()
    }

    @Test
    fun `a sync sending, waiting for its first try, or nothing at all is left alone`() {
        assertThat(backedOff(emptyList())).isFalse()
        assertThat(backedOff(listOf(SUCCEEDED to 0, CANCELLED to 1))).isFalse()
        assertThat(backedOff(listOf(ENQUEUED to 0))).isFalse()
        assertThat(backedOff(listOf(RUNNING to 2, BLOCKED to 0))).isFalse()
        assertThat(backedOff(listOf(ENQUEUED to 2, RUNNING to 0))).isFalse()
    }
}
