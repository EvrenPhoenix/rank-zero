package app.rankzero.android.feature.auth

/**
 * Client-side validation mirroring `backend/src/lib/auth/password.ts`.
 * Server-side validation remains the authority; these helpers provide immediate feedback.
 */
object AuthValidation {
    const val USERNAME_MIN = 3
    const val USERNAME_MAX = 20
    const val ACCOUNT_PASSWORD_MIN = 8
    const val OWNERSHIP_PASSWORD_MIN = 10
    const val PASSWORD_MAX = 128

    private val USERNAME_RE = Regex("^[A-Za-z0-9]{3,20}$")
    private val LETTER_RE = Regex("[A-Za-z]")
    private val DIGIT_RE = Regex("[0-9]")
    private val CONTROL_CHAR_RE = Regex("[\\x00-\\x1f\\x7f]")
    private val RESERVED = listOf("admin", "system", "rankzero", "rank_zero", "support", "moderator", "official", "staff")

    fun validateUsername(name: String): String? {
        if (!USERNAME_RE.matches(name)) return "3–20 letters and numbers only."
        val lower = name.lowercase()
        if (RESERVED.any { lower.contains(it) }) return "That name is reserved."
        return null
    }

    private fun validatePasswordBase(password: String, label: String, minLength: Int, username: String): String? {
        if (password.length < minLength || password.length > PASSWORD_MAX) {
            return "$label must be $minLength–$PASSWORD_MAX characters."
        }
        if (CONTROL_CHAR_RE.containsMatchIn(password)) return "$label contains invalid characters."
        if (password.isBlank()) return "$label cannot be blank."
        if (!LETTER_RE.containsMatchIn(password) || !DIGIT_RE.containsMatchIn(password)) {
            return "$label must include at least one letter and one number."
        }
        if (username.isNotBlank() && password.trim().equals(username.trim(), ignoreCase = true)) {
            return "$label cannot be the same as your username."
        }
        return null
    }

    fun passwordsMatch(a: String, b: String): Boolean =
        a == b || a.trim().equals(b.trim(), ignoreCase = true)

    fun validateAccountPassword(password: String, username: String): String? =
        validatePasswordBase(password, "Account password", ACCOUNT_PASSWORD_MIN, username)

    fun validateOwnershipPassword(ownershipPassword: String, accountPassword: String?, username: String): String? {
        validatePasswordBase(ownershipPassword, "Ownership password", OWNERSHIP_PASSWORD_MIN, username)?.let { return it }
        if (accountPassword != null && accountPassword.isNotEmpty() && passwordsMatch(ownershipPassword, accountPassword)) {
            return "Ownership password must be different from your account password."
        }
        return null
    }

    fun validateConfirm(password: String, confirm: String, label: String): String? {
        if (confirm.isEmpty()) return null
        return if (password != confirm) "$label do not match." else null
    }
}
