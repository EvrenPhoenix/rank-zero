package app.rankzero.android.feature.party

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InviteCodeTest {
    @Test
    fun `typed and pasted codes become the bare code`() {
        assertThat(cleanInviteCode("abcd-efgh")).isEqualTo("ABCDEFGH")
        assertThat(cleanInviteCode("ABCD EFGH")).isEqualTo("ABCDEFGH")
        assertThat(cleanInviteCode(" k7mp 2q9x \n")).isEqualTo("K7MP2Q9X")
    }

    @Test
    fun `codes stop at eight symbols`() {
        assertThat(cleanInviteCode("ABCDEFGHJK")).isEqualTo("ABCDEFGH")
    }

    @Test
    fun `a pasted invite message gives its code`() {
        assertThat(cleanInviteCode("Join my party in Rank Zero. Code: K7MP2Q9X")).isEqualTo("K7MP2Q9X")
        assertThat(cleanInviteCode("Code: k7mp-2q9x, see you there")).isEqualTo("K7MP2Q9X")
    }
}
