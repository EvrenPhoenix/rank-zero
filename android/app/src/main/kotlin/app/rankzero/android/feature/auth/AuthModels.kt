package app.rankzero.android.feature.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.isConflict
import app.rankzero.core.data.repository.isTooFast
import app.rankzero.core.data.repository.userMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthScreenMode { WELCOME, CREATE_ACCOUNT, SIGN_IN, RECOVER }

sealed interface UsernameStatus {
    data object Idle : UsernameStatus
    data object Checking : UsernameStatus
    data class Available(val username: String, val message: String = "Username available") : UsernameStatus
    data class Taken(val username: String, val message: String = "Username already taken") : UsernameStatus
    data class Invalid(val message: String) : UsernameStatus
    data class RateLimited(val message: String = "Too many requests. Please try again shortly.") : UsernameStatus
    data class Error(val message: String = "Unable to check availability") : UsernameStatus
}

private data class CachedUsernameStatus(val status: UsernameStatus, val storedAtMs: Long)

data class AuthUiState(
    val mode: AuthScreenMode = AuthScreenMode.WELCOME,
    val username: String = "",
    val recoveryKeyInput: String = "",
    val usernameStatus: UsernameStatus = UsernameStatus.Idle,
    val busy: Boolean = false,
    val busyLabel: String? = null,
    val error: String? = null,
    val notice: String? = null,
    val legalDialog: LegalDoc? = null,
)

enum class LegalDoc { PRIVACY, TERMS }

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val player: PlayerRepository,
    private val passkeys: PasskeyClient,
) : ViewModel() {
    internal var nowMs: () -> Long = { System.currentTimeMillis() }
    internal var isRateLimited: (Throwable) -> Boolean = { it.isTooFast() }

    private fun Throwable.authErrorMessage(): String =
        if (isRateLimited(this)) "Too many requests. Please try again shortly." else userMessage()

    private val _ui = MutableStateFlow(AuthUiState())
    val ui = _ui.asStateFlow()

    private var availabilityJob: Job? = null
    private var availabilitySeq = 0L
    private val availabilityCache = mutableMapOf<String, CachedUsernameStatus>()

    fun navigate(mode: AuthScreenMode) {
        if (_ui.value.busy) return
        availabilityJob?.cancel()
        _ui.update {
            it.copy(
                mode = mode,
                error = null,
                notice = null,
                recoveryKeyInput = if (mode == AuthScreenMode.RECOVER) it.recoveryKeyInput else "",
                usernameStatus = if (mode == AuthScreenMode.CREATE_ACCOUNT) UsernameStatus.Idle else it.usernameStatus,
            )
        }
        if (mode == AuthScreenMode.CREATE_ACCOUNT && _ui.value.username.isNotEmpty()) {
            scheduleAvailabilityCheck(_ui.value.username)
        }
    }

    fun openLegal(doc: LegalDoc?) = _ui.update { it.copy(legalDialog = doc) }

    fun dismissError() = _ui.update { it.copy(error = null) }

    fun onUsernameChanged(raw: String) {
        // Strip line breaks without stripping internal spaces so user gets clear feedback.
        val cleaned = raw.replace("\n", "").replace("\r", "").take(AuthValidation.USERNAME_MAX + 1)
        _ui.update { it.copy(username = cleaned, error = null, notice = null) }
        if (_ui.value.mode == AuthScreenMode.CREATE_ACCOUNT) {
            scheduleAvailabilityCheck(cleaned)
        }
    }

    fun onRecoveryKeyChanged(raw: String) {
        // Allow pasted lowercase, spaces, hyphens, or full backup text.
        val stripped = raw.trim().take(120)
        _ui.update { it.copy(recoveryKeyInput = stripped, error = null, notice = null) }
    }

    fun applyImportedRecoveryKey(content: String) {
        val extracted = RecoveryKeyUtils.extractKey(content)
        if (extracted != null) {
            _ui.update {
                it.copy(
                    recoveryKeyInput = extracted,
                    error = null,
                    notice = "Recovery key loaded. Check your username and continue.",
                )
            }
        } else {
            _ui.update { it.copy(error = "We couldn't find a valid 32-character recovery key in that file or image.") }
        }
    }

    private fun cacheStatus(cacheKey: String, status: UsernameStatus) {
        availabilityCache[cacheKey] = CachedUsernameStatus(status, nowMs())
    }

    private fun freshCached(cacheKey: String, username: String): UsernameStatus? {
        val entry = availabilityCache[cacheKey] ?: return null
        if (nowMs() - entry.storedAtMs > AVAILABILITY_CACHE_TTL_MS) {
            availabilityCache.remove(cacheKey)
            return null
        }
        return when (val cached = entry.status) {
            is UsernameStatus.Available -> cached.copy(username = username)
            is UsernameStatus.Taken -> cached.copy(username = username)
            else -> null
        }
    }

    private fun scheduleAvailabilityCheck(username: String) {
        availabilityJob?.cancel()
        val seq = ++availabilitySeq
        if (username.isEmpty()) {
            _ui.update { it.copy(usernameStatus = UsernameStatus.Idle) }
            return
        }
        val rule = AuthValidation.checkUsername(username)
        if (rule is AuthValidation.RuleResult.Invalid) {
            _ui.update { it.copy(usernameStatus = UsernameStatus.Invalid(rule.message)) }
            return
        }
        val cacheKey = username.lowercase()
        freshCached(cacheKey, username)?.let { cached ->
            _ui.update { it.copy(usernameStatus = cached) }
            return
        }
        _ui.update { it.copy(usernameStatus = UsernameStatus.Checking) }
        availabilityJob = viewModelScope.launch {
            delay(AVAILABILITY_DEBOUNCE_MS)
            val result = player.checkUsernameAvailable(username)
            if (seq != availabilitySeq || _ui.value.mode != AuthScreenMode.CREATE_ACCOUNT) return@launch
            val status = result.fold(
                onSuccess = { dto ->
                    when {
                        !dto.valid -> UsernameStatus.Invalid(dto.message.ifBlank { "Invalid username" })
                        dto.code == "ok" && dto.available ->
                            UsernameStatus.Available(username, "Username available").also { cacheStatus(cacheKey, it) }
                        dto.code == "taken" && !dto.available ->
                            UsernameStatus.Taken(username, "Username already taken").also { cacheStatus(cacheKey, it) }
                        // Unexpected server response must never masquerade as "already taken".
                        else -> UsernameStatus.Error("Unable to check availability")
                    }
                },
                onFailure = { err ->
                    if (isRateLimited(err)) {
                        UsernameStatus.RateLimited("Too many requests. Please try again shortly.")
                    } else {
                        UsernameStatus.Error("Unable to check availability")
                    }
                },
            )
            _ui.update { it.copy(usernameStatus = status) }
        }
    }

    fun retryAvailabilityCheck() {
        val current = _ui.value.username
        availabilityCache.remove(current.lowercase())
        scheduleAvailabilityCheck(current)
    }

    fun createAccount(context: Context) {
        val s = _ui.value
        if (s.busy) return
        val rule = AuthValidation.checkUsername(s.username)
        if (rule is AuthValidation.RuleResult.Invalid) {
            _ui.update { it.copy(error = rule.message, usernameStatus = UsernameStatus.Invalid(rule.message)) }
            return
        }
        if (s.usernameStatus !is UsernameStatus.Available) return

        _ui.update { it.copy(busy = true, busyLabel = "Creating your passkey…", error = null, notice = null) }
        viewModelScope.launch {
            val start = player.registerStart(s.username)
            val challenge = start.getOrElse { err ->
                val msg = err.authErrorMessage()
                if (err.isConflict() && msg.contains("already taken", ignoreCase = true)) {
                    cacheStatus(s.username.lowercase(), UsernameStatus.Taken(s.username))
                    _ui.update { it.copy(busy = false, busyLabel = null, error = msg, usernameStatus = UsernameStatus.Taken(s.username)) }
                } else {
                    _ui.update { it.copy(busy = false, busyLabel = null, error = msg) }
                }
                return@launch
            }
            when (val cred = passkeys.createPasskey(context, challenge.options)) {
                is PasskeyOutcome.Cancelled -> {
                    availabilityCache.remove(s.username.lowercase())
                    _ui.update {
                        it.copy(
                            busy = false,
                            busyLabel = null,
                            notice = "Passkey setup was cancelled. Your username hasn't been used — try again whenever you're ready.",
                        )
                    }
                }
                is PasskeyOutcome.Failure -> {
                    availabilityCache.remove(s.username.lowercase())
                    _ui.update { it.copy(busy = false, busyLabel = null, error = cred.message) }
                }
                is PasskeyOutcome.Success -> {
                    _ui.update { it.copy(busyLabel = "Securing your account…") }
                    player.registerFinish(challenge.challengeId, cred.responseJson)
                        .onSuccess {
                            _ui.update { it.copy(busy = false, busyLabel = null, error = null) }
                        }
                        .onFailure { err ->
                            val msg = err.authErrorMessage()
                            if (err.isConflict() && msg.contains("already taken", ignoreCase = true)) {
                                cacheStatus(s.username.lowercase(), UsernameStatus.Taken(s.username))
                                _ui.update { it.copy(busy = false, busyLabel = null, error = msg, usernameStatus = UsernameStatus.Taken(s.username)) }
                            } else {
                                _ui.update { it.copy(busy = false, busyLabel = null, error = msg) }
                            }
                        }
                }
            }
        }
    }

    fun signInWithPasskey(context: Context) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, busyLabel = "Waiting for your passkey…", error = null, notice = null) }
        viewModelScope.launch {
            val start = player.loginStart(null)
            val challenge = start.getOrElse { err ->
                _ui.update { it.copy(busy = false, busyLabel = null, error = err.authErrorMessage()) }
                return@launch
            }
            when (val cred = passkeys.getPasskey(context, challenge.options)) {
                is PasskeyOutcome.Cancelled -> {
                    _ui.update { it.copy(busy = false, busyLabel = null, notice = "Sign-in cancelled.") }
                }
                is PasskeyOutcome.Failure -> {
                    _ui.update { it.copy(busy = false, busyLabel = null, error = cred.message) }
                }
                is PasskeyOutcome.Success -> {
                    _ui.update { it.copy(busyLabel = "Signing you in…") }
                    player.loginFinish(challenge.challengeId, cred.responseJson)
                        .onSuccess { _ui.update { it.copy(busy = false, busyLabel = null) } }
                        .onFailure { err -> _ui.update { it.copy(busy = false, busyLabel = null, error = err.authErrorMessage()) } }
                }
            }
        }
    }

    fun recoverAccount(context: Context) {
        val s = _ui.value
        if (s.busy) return
        val username = s.username.trim()
        val key = RecoveryKeyUtils.normalise(s.recoveryKeyInput)
        if (username.isEmpty()) {
            _ui.update { it.copy(error = "Enter your account username.") }
            return
        }
        if (!RecoveryKeyUtils.isValid(key)) {
            _ui.update { it.copy(error = "Enter all 32 characters of your recovery key (letters A–Z excluding I and O, and digits 2–9).") }
            return
        }
        _ui.update { it.copy(busy = true, busyLabel = "Checking recovery details…", error = null, notice = null) }
        viewModelScope.launch {
            val start = player.recoverStart(username, key)
            val challenge = start.getOrElse { err ->
                _ui.update { it.copy(busy = false, busyLabel = null, error = err.authErrorMessage()) }
                return@launch
            }
            _ui.update { it.copy(busyLabel = "Create your new passkey…") }
            when (val cred = passkeys.createPasskey(context, challenge.options)) {
                is PasskeyOutcome.Cancelled -> {
                    _ui.update {
                        it.copy(
                            busy = false,
                            busyLabel = null,
                            notice = "Recovery was paused before creating a new passkey. Your existing recovery key and account weren't changed.",
                        )
                    }
                }
                is PasskeyOutcome.Failure -> {
                    _ui.update { it.copy(busy = false, busyLabel = null, error = cred.message) }
                }
                is PasskeyOutcome.Success -> {
                    _ui.update { it.copy(busyLabel = "Updating your account security…") }
                    player.recoverFinish(challenge.challengeId, cred.responseJson, label = "Recovered passkey")
                        .onSuccess {
                            _ui.update { it.copy(busy = false, busyLabel = null, recoveryKeyInput = "", error = null) }
                        }
                        .onFailure { err ->
                            _ui.update { it.copy(busy = false, busyLabel = null, error = err.authErrorMessage()) }
                        }
                }
            }
        }
    }

    companion object {
        internal const val AVAILABILITY_DEBOUNCE_MS = 350L
        internal const val AVAILABILITY_CACHE_TTL_MS = 30_000L
    }
}
