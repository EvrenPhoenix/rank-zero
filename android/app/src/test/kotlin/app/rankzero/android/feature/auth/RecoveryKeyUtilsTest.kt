package app.rankzero.android.feature.auth

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RecoveryKeyUtilsTest {
    private val sample = "K7XM-9PQR-4TWN-8HDF-6ZBY-3VJK-5MRC-2XGA"

    @Test
    fun `validates exact 32-char unambiguous alphabet and rejects O, 0, I, 1 and symbols`() {
        assertThat(RecoveryKeyUtils.isValid(sample)).isTrue()
        assertThat(RecoveryKeyUtils.isValid(sample.lowercase().replace("-", "  "))).isTrue()
        assertThat(RecoveryKeyUtils.normalise(sample)).hasLength(32)
        assertThat(RecoveryKeyUtils.groups(sample)).hasSize(8)

        assertThat(RecoveryKeyUtils.isValid("A".repeat(31))).isFalse()
        assertThat(RecoveryKeyUtils.isValid("O" + "A".repeat(31))).isFalse()
        assertThat(RecoveryKeyUtils.isValid("0" + "A".repeat(31))).isFalse()
        assertThat(RecoveryKeyUtils.isValid("I" + "A".repeat(31))).isFalse()
        assertThat(RecoveryKeyUtils.isValid("1" + "A".repeat(31))).isFalse()
        assertThat(RecoveryKeyUtils.isValid("!" + "A".repeat(31))).isFalse()
    }

    @Test
    fun `extracts key cleanly from exported text backup`() {
        val fileText = RecoveryKeyUtils.exportText(sample, "Kestrel99")
        assertThat(fileText).contains(sample)
        assertThat(RecoveryKeyUtils.extractKey(fileText)).isEqualTo(sample)
    }

    @Test
    fun `picks two distinct verification group indices in range`() {
        repeat(20) {
            val (a, b) = RecoveryKeyUtils.pickVerificationGroups()
            assertThat(a).isIn(0..7)
            assertThat(b).isIn(0..7)
            assertThat(a).isNotEqualTo(b)
        }
    }

    @Test
    fun `offline ZXing QR round-trip preserves exact 32-char key`() {
        val bmp = RecoveryKeyUtils.generateQrBitmap(sample, sizePx = 400)
        assertThat(bmp.width).isEqualTo(400)
        assertThat(RecoveryKeyUtils.decodeQrBitmap(bmp)).isEqualTo(sample)
    }
}
