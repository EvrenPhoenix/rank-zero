package app.rankzero.android.feature.auth

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AuthValidationTest {
    @Test
    fun `username rules accept ASCII alphanumeric preserving case and reject invalid or reserved names`() {
        assertThat(AuthValidation.validateUsername("Knox99")).isNull()
        assertThat(AuthValidation.validateUsername("Evren")).isNull()
        assertThat(AuthValidation.validateUsername("Evren99")).isNull()
        assertThat(AuthValidation.validateUsername("Groot")).isNull()
        assertThat(AuthValidation.validateUsername("Navigate")).isNull()
        assertThat(AuthValidation.validateUsername("Submit")).isNull()
        assertThat(AuthValidation.validateUsername("Player1")).isNull()
        assertThat(AuthValidation.validateUsername("Hunter99")).isNull()
        assertThat(AuthValidation.validateUsername("abc")).isNull()
        assertThat(AuthValidation.validateUsername("A".repeat(20))).isNull()

        assertThat(AuthValidation.validateUsername("ab")).isEqualTo("Username too short")
        assertThat(AuthValidation.validateUsername("A".repeat(21))).isEqualTo("Username too long")
        assertThat(AuthValidation.validateUsername("bad_name")).isEqualTo("Invalid characters")
        assertThat(AuthValidation.validateUsername("has space")).isEqualTo("Invalid characters")
        assertThat(AuthValidation.validateUsername("Admin")).isEqualTo("Username unavailable")
        assertThat(AuthValidation.validateUsername("RankZeroBoss")).isEqualTo("Username unavailable")
        assertThat(AuthValidation.validateUsername("OfficialSupport")).isEqualTo("Username unavailable")
    }
}
