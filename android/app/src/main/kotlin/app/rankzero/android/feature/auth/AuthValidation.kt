package app.rankzero.android.feature.auth

/**
 * Client-side validation mirroring `backend/src/lib/auth/username.ts` and `recovery-key.ts`.
 * Server-side validation remains authoritative; these helpers provide instant, accessible feedback.
 */
object AuthValidation {
    const val USERNAME_MIN = 3
    const val USERNAME_MAX = 20

    private val USERNAME_ALLOWED = Regex("^[A-Za-z0-9]+$")
    private val RESERVED_EXACT = setOf(
        "admin", "administrator", "system", "rankzero", "rank0", "support", "help",
        "helpdesk", "mod", "moderator", "official", "staff", "security", "owner",
        "founder", "developer", "devteam", "root", "superuser", "noreply", "api",
        "auth", "billing", "privacy", "terms", "legal", "status", "health", "null",
        "undefined", "none", "anonymous", "deleted", "bot", "service",
    )
    private val RESERVED_PREFIXES = listOf("admin", "official", "rankzero", "rank0", "support", "moderator", "system")

    sealed interface RuleResult {
        data object Valid : RuleResult
        data class Invalid(val code: String, val message: String) : RuleResult
    }

    fun checkUsername(raw: String): RuleResult {
        if (raw.length < USERNAME_MIN) return RuleResult.Invalid("too_short", "Username too short")
        if (raw.length > USERNAME_MAX) return RuleResult.Invalid("too_long", "Username too long")
        if (!USERNAME_ALLOWED.matches(raw)) return RuleResult.Invalid("invalid_chars", "Invalid characters")
        val lower = raw.lowercase()
        if (lower in RESERVED_EXACT || RESERVED_PREFIXES.any { lower.startsWith(it) && lower != it }) {
            return RuleResult.Invalid("reserved", "Username unavailable")
        }
        return RuleResult.Valid
    }

    fun validateUsername(name: String): String? =
        (checkUsername(name) as? RuleResult.Invalid)?.message
}
