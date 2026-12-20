package app.rankzero.android.feature.auth

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AuthValidationTest {
    @Test
    fun `username requires 3 to 20 ASCII letters and numbers only`() {
        assertThat(AuthValidation.validateUsername("IronWolf99")).isNull()
        assertThat(AuthValidation.validateUsername("abc")).isNull()
        assertThat(AuthValidation.validateUsername("A1b2C3d4E5f6G7h8I9j0")).isNull()

        assertThat(AuthValidation.validateUsername("ab")).isNotNull()
        assertThat(AuthValidation.validateUsername("A1b2C3d4E5f6G7h8I9j0X")).isNotNull()
        assertThat(AuthValidation.validateUsername("bad_name")).isNotNull()
        assertThat(AuthValidation.validateUsername("bad name")).isNotNull()
        assertThat(AuthValidation.validateUsername("bad-name")).isNotNull()
        assertThat(AuthValidation.validateUsername("SystemAdmin")).isNotNull()
    }

    @Test
    fun `account password requires 8+ chars with letter and digit and cannot equal username`() {
        assertThat(AuthValidation.validateAccountPassword("AlphaPass99", "IronWolf")).isNull()

        assertThat(AuthValidation.validateAccountPassword("Pass12", "IronWolf")).isNotNull()
        assertThat(AuthValidation.validateAccountPassword("OnlyLetters", "IronWolf")).isNotNull()
        assertThat(AuthValidation.validateAccountPassword("123456789", "IronWolf")).isNotNull()
        assertThat(AuthValidation.validateAccountPassword("ironwolf99", "IronWolf99")).isNotNull()
        assertThat(AuthValidation.validateAccountPassword("        ", "IronWolf")).isNotNull()
    }

    @Test
    fun `ownership password requires 10+ chars and must differ from account password`() {
        assertThat(AuthValidation.validateOwnershipPassword("OwnerVault77", "AlphaPass99", "IronWolf")).isNull()

        assertThat(AuthValidation.validateOwnershipPassword("Short123", "AlphaPass99", "IronWolf")).isNotNull()
        assertThat(AuthValidation.validateOwnershipPassword("NoDigitsHere", "AlphaPass99", "IronWolf")).isNotNull()
        assertThat(AuthValidation.validateOwnershipPassword("AlphaPass99", "AlphaPass99", "IronWolf")).isNotNull()
        assertThat(AuthValidation.validateOwnershipPassword("alphapass99", "AlphaPass99", "IronWolf")).isNotNull()
        assertThat(AuthValidation.validateOwnershipPassword("IronWolf999", "AlphaPass99", "IronWolf999")).isNotNull()
    }

    @Test
    fun `confirm check flags mismatches only after input begins`() {
        assertThat(AuthValidation.validateConfirm("AlphaPass99", "", "Account passwords")).isNull()
        assertThat(AuthValidation.validateConfirm("AlphaPass99", "AlphaPass99", "Account passwords")).isNull()
        assertThat(AuthValidation.validateConfirm("AlphaPass99", "AlphaPass98", "Account passwords"))
            .isEqualTo("Account passwords do not match.")
    }
}
