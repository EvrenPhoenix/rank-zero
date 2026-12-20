package app.rankzero.android.feature.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.term
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.RzPasswordField
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode { SIGN_IN, REGISTER, RECOVER }

sealed interface UsernameStatus {
    data object Idle : UsernameStatus
    data object Checking : UsernameStatus
    data class Available(val username: String, val message: String) : UsernameStatus
    data class Taken(val username: String, val message: String) : UsernameStatus
    data class Invalid(val message: String) : UsernameStatus
    data class Error(val message: String) : UsernameStatus
}

data class SignInUi(
    val mode: AuthMode = AuthMode.SIGN_IN,
    val username: String = "",
    val accountPassword: String = "",
    val confirmAccountPassword: String = "",
    val ownershipPassword: String = "",
    val confirmOwnershipPassword: String = "",
    val usernameStatus: UsernameStatus = UsernameStatus.Idle,
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
)

@HiltViewModel
class SignInViewModel @Inject constructor(private val player: PlayerRepository) : ViewModel() {
    private val _ui = MutableStateFlow(SignInUi())
    val ui = _ui.asStateFlow()

    private var availabilityJob: Job? = null
    private val availabilityCache = mutableMapOf<String, UsernameStatus>()

    fun setMode(mode: AuthMode) {
        if (_ui.value.busy) return
        availabilityJob?.cancel()
        _ui.update { current ->
            val next = current.copy(
                mode = mode,
                accountPassword = "",
                confirmAccountPassword = "",
                ownershipPassword = "",
                confirmOwnershipPassword = "",
                error = null,
                notice = if (mode == current.mode) current.notice else null,
                usernameStatus = UsernameStatus.Idle,
            )
            next
        }
        if (mode == AuthMode.REGISTER && _ui.value.username.isNotEmpty()) {
            scheduleAvailabilityCheck(_ui.value.username)
        }
    }

    fun onUsernameChanged(raw: String) {
        val clipped = raw.take(AuthValidation.USERNAME_MAX)
        _ui.update { it.copy(username = clipped, error = null, notice = null) }
        if (_ui.value.mode == AuthMode.REGISTER) {
            scheduleAvailabilityCheck(clipped)
        }
    }

    fun onAccountPasswordChanged(value: String) =
        _ui.update { it.copy(accountPassword = value.take(AuthValidation.PASSWORD_MAX), error = null, notice = null) }

    fun onConfirmAccountPasswordChanged(value: String) =
        _ui.update { it.copy(confirmAccountPassword = value.take(AuthValidation.PASSWORD_MAX), error = null) }

    fun onOwnershipPasswordChanged(value: String) =
        _ui.update { it.copy(ownershipPassword = value.take(AuthValidation.PASSWORD_MAX), error = null) }

    fun onConfirmOwnershipPasswordChanged(value: String) =
        _ui.update { it.copy(confirmOwnershipPassword = value.take(AuthValidation.PASSWORD_MAX), error = null) }

    private fun scheduleAvailabilityCheck(username: String) {
        availabilityJob?.cancel()
        if (username.isEmpty()) {
            _ui.update { it.copy(usernameStatus = UsernameStatus.Idle) }
            return
        }
        AuthValidation.validateUsername(username)?.let { reason ->
            _ui.update { it.copy(usernameStatus = UsernameStatus.Invalid(reason)) }
            return
        }
        val key = username.lowercase()
        availabilityCache[key]?.let { cached ->
            val status = when (cached) {
                is UsernameStatus.Available -> cached.copy(username = username)
                is UsernameStatus.Taken -> cached.copy(username = username)
                else -> cached
            }
            _ui.update { it.copy(usernameStatus = status) }
            return
        }
        _ui.update { it.copy(usernameStatus = UsernameStatus.Checking) }
        availabilityJob = viewModelScope.launch {
            delay(AVAILABILITY_DEBOUNCE_MS)
            val result = player.checkUsernameAvailable(username)
            if (!_ui.value.username.equals(username, ignoreCase = true) || _ui.value.mode != AuthMode.REGISTER) return@launch
            val status = result.fold(
                onSuccess = { dto ->
                    when {
                        !dto.valid -> UsernameStatus.Invalid(dto.message)
                        dto.available -> UsernameStatus.Available(username, dto.message).also { availabilityCache[key] = it }
                        else -> UsernameStatus.Taken(username, dto.message).also { availabilityCache[key] = it }
                    }
                },
                onFailure = { UsernameStatus.Error(it.userMessage()) },
            )
            _ui.update { it.copy(usernameStatus = status) }
        }
    }

    fun submitSignIn() {
        val s = _ui.value
        if (s.busy) return
        val username = s.username.trim()
        if (username.isEmpty() || s.accountPassword.isEmpty()) {
            _ui.update { it.copy(error = "Enter your username and account password.") }
            return
        }
        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            val r = player.loginWithPassword(username, s.accountPassword)
            _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage()) }
        }
    }

    fun submitRegister() {
        val s = _ui.value
        if (s.busy) return
        val usernameError = AuthValidation.validateUsername(s.username)
        if (usernameError != null) {
            _ui.update { it.copy(error = usernameError, usernameStatus = UsernameStatus.Invalid(usernameError)) }
            return
        }
        if (s.usernameStatus is UsernameStatus.Taken) {
            _ui.update { it.copy(error = s.usernameStatus.message) }
            return
        }
        val acctErr = AuthValidation.validateAccountPassword(s.accountPassword, s.username)
        if (acctErr != null) {
            _ui.update { it.copy(error = acctErr) }
            return
        }
        if (s.accountPassword != s.confirmAccountPassword) {
            _ui.update { it.copy(error = "Account passwords do not match.") }
            return
        }
        val ownerErr = AuthValidation.validateOwnershipPassword(s.ownershipPassword, s.accountPassword, s.username)
        if (ownerErr != null) {
            _ui.update { it.copy(error = ownerErr) }
            return
        }
        if (s.ownershipPassword != s.confirmOwnershipPassword) {
            _ui.update { it.copy(error = "Ownership passwords do not match.") }
            return
        }

        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            val r = player.registerWithPassword(s.username, s.accountPassword, s.ownershipPassword)
            r.onFailure { err ->
                val msg = err.userMessage()
                val takenStatus = if (msg.contains("already taken", ignoreCase = true)) {
                    availabilityCache[s.username.lowercase()] = UsernameStatus.Taken(s.username, "Username already taken")
                    UsernameStatus.Taken(s.username, "Username already taken")
                } else {
                    s.usernameStatus
                }
                _ui.update { it.copy(busy = false, error = msg, usernameStatus = takenStatus) }
            }.onSuccess {
                _ui.update { it.copy(busy = false) }
            }
        }
    }

    fun submitRecover() {
        val s = _ui.value
        if (s.busy) return
        val username = s.username.trim()
        if (username.isEmpty() || s.ownershipPassword.isEmpty()) {
            _ui.update { it.copy(error = "Enter your username and ownership password.") }
            return
        }
        val acctErr = AuthValidation.validateAccountPassword(s.accountPassword, username)
        if (acctErr != null) {
            _ui.update { it.copy(error = acctErr) }
            return
        }
        if (AuthValidation.passwordsMatch(s.accountPassword, s.ownershipPassword)) {
            _ui.update { it.copy(error = "Account password must be different from your ownership password.") }
            return
        }
        if (s.accountPassword != s.confirmAccountPassword) {
            _ui.update { it.copy(error = "New account passwords do not match.") }
            return
        }
        _ui.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            val r = player.resetAccountPassword(username, s.ownershipPassword, s.accountPassword)
            r.onSuccess {
                _ui.update {
                    it.copy(
                        mode = AuthMode.SIGN_IN,
                        username = username,
                        accountPassword = "",
                        confirmAccountPassword = "",
                        ownershipPassword = "",
                        confirmOwnershipPassword = "",
                        busy = false,
                        error = null,
                        notice = "Account password reset. Sign in with your new password.",
                    )
                }
            }.onFailure { err ->
                _ui.update { it.copy(busy = false, error = err.userMessage()) }
            }
        }
    }

    companion object {
        internal const val AVAILABILITY_DEBOUNCE_MS = 350L
    }
}

@Composable
fun SignInScreen(vm: SignInViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    SignInContent(
        ui = ui,
        onModeChange = vm::setMode,
        onUsernameChange = vm::onUsernameChanged,
        onAccountPasswordChange = vm::onAccountPasswordChanged,
        onConfirmAccountPasswordChange = vm::onConfirmAccountPasswordChanged,
        onOwnershipPasswordChange = vm::onOwnershipPasswordChanged,
        onConfirmOwnershipPasswordChange = vm::onConfirmOwnershipPasswordChanged,
        onSubmitSignIn = vm::submitSignIn,
        onSubmitRegister = vm::submitRegister,
        onSubmitRecover = vm::submitRecover,
    )
}

/** Sign-in, registration and recovery drawn from plain state so screenshot tests can render every mode. */
@Composable
internal fun SignInContent(
    ui: SignInUi,
    onModeChange: (AuthMode) -> Unit = {},
    onUsernameChange: (String) -> Unit = {},
    onAccountPasswordChange: (String) -> Unit = {},
    onConfirmAccountPasswordChange: (String) -> Unit = {},
    onOwnershipPasswordChange: (String) -> Unit = {},
    onConfirmOwnershipPasswordChange: (String) -> Unit = {},
    onSubmitSignIn: () -> Unit = {},
    onSubmitRegister: () -> Unit = {},
    onSubmitRecover: () -> Unit = {},
) {
    var showAccountPw by rememberSaveable { mutableStateOf(false) }
    var showConfirmAccountPw by rememberSaveable { mutableStateOf(false) }
    var showOwnershipPw by rememberSaveable { mutableStateOf(false) }
    var showConfirmOwnershipPw by rememberSaveable { mutableStateOf(false) }

    val windowTitle = when (ui.mode) {
        AuthMode.SIGN_IN -> stringResource(R.string.auth_title_signin)
        AuthMode.REGISTER -> stringResource(R.string.auth_title_register)
        AuthMode.RECOVER -> stringResource(R.string.auth_title_recover)
    }
    val accountPwLabel = stringResource(R.string.auth_account_password)
    val confirmAccountPwLabel = stringResource(R.string.auth_confirm_account_password)
    val newAccountPwLabel = stringResource(R.string.auth_new_account_password)
    val confirmNewAccountPwLabel = stringResource(R.string.auth_confirm_new_account_password)
    val ownershipPwLabel = stringResource(R.string.auth_ownership_password)
    val confirmOwnershipPwLabel = stringResource(R.string.auth_confirm_ownership_password)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppMark()
                Text(
                    term("app_name").uppercase(),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 6.sp),
                    color = RzColors.TextPrimary,
                )
                Text(term("tagline"), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            }

            if (ui.mode != AuthMode.RECOVER) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RzChip(
                        text = stringResource(R.string.auth_tab_signin),
                        selected = ui.mode == AuthMode.SIGN_IN,
                        onClick = { onModeChange(AuthMode.SIGN_IN) },
                        modifier = Modifier.weight(1f),
                        enabled = !ui.busy,
                        role = Role.RadioButton,
                    )
                    RzChip(
                        text = stringResource(R.string.auth_tab_register),
                        selected = ui.mode == AuthMode.REGISTER,
                        onClick = { onModeChange(AuthMode.REGISTER) },
                        modifier = Modifier.weight(1f),
                        enabled = !ui.busy,
                        role = Role.RadioButton,
                    )
                }
            }

            SystemWindow(label = windowTitle) {
                when (ui.mode) {
                    AuthMode.SIGN_IN -> {
                        Text(
                            stringResource(R.string.auth_signin_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = RzColors.TextMuted,
                        )
                        RzTextField(
                            value = ui.username,
                            onValueChange = onUsernameChange,
                            label = stringResource(R.string.auth_username),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        RzPasswordField(
                            value = ui.accountPassword,
                            onValueChange = onAccountPasswordChange,
                            label = accountPwLabel,
                            visible = showAccountPw,
                            onToggleVisible = { showAccountPw = !showAccountPw },
                            showLabel = stringResource(R.string.auth_show_password, accountPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, accountPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { onSubmitSignIn() }),
                        )
                        FeedbackBanner(ui.notice, ui.error)
                        GlowButton(
                            text = stringResource(R.string.auth_action_signin),
                            onClick = onSubmitSignIn,
                            loading = ui.busy,
                            enabled = ui.username.isNotBlank() && ui.accountPassword.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            onClick = { onModeChange(AuthMode.RECOVER) },
                            enabled = !ui.busy,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(stringResource(R.string.auth_forgot_password), color = RzColors.Cyan)
                        }
                    }

                    AuthMode.REGISTER -> {
                        Text(
                            stringResource(R.string.auth_register_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = RzColors.TextMuted,
                        )
                        val (usernameHelper, usernameColor, usernameError) = when (val st = ui.usernameStatus) {
                            UsernameStatus.Idle -> Triple(stringResource(R.string.auth_username_help), RzColors.TextMuted, false)
                            UsernameStatus.Checking -> Triple(stringResource(R.string.auth_username_checking), RzColors.TextMuted, false)
                            is UsernameStatus.Available -> Triple(st.message, RzColors.Success, false)
                            is UsernameStatus.Taken -> Triple(st.message, RzColors.Danger, true)
                            is UsernameStatus.Invalid -> Triple(st.message, RzColors.Danger, true)
                            is UsernameStatus.Error -> Triple(st.message, RzColors.Warning, true)
                        }
                        RzTextField(
                            value = ui.username,
                            onValueChange = onUsernameChange,
                            label = stringResource(R.string.auth_username),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            isError = usernameError,
                            supportingText = usernameHelper,
                            supportingTextColor = usernameColor,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )

                        val acctValidation = if (ui.accountPassword.isNotEmpty()) {
                            AuthValidation.validateAccountPassword(ui.accountPassword, ui.username)
                        } else null
                        RzPasswordField(
                            value = ui.accountPassword,
                            onValueChange = onAccountPasswordChange,
                            label = accountPwLabel,
                            visible = showAccountPw,
                            onToggleVisible = { showAccountPw = !showAccountPw },
                            showLabel = stringResource(R.string.auth_show_password, accountPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, accountPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            isError = acctValidation != null,
                            supportingText = acctValidation ?: stringResource(R.string.auth_account_password_help),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        val acctConfirmErr = AuthValidation.validateConfirm(
                            ui.accountPassword,
                            ui.confirmAccountPassword,
                            "Account passwords",
                        )
                        RzPasswordField(
                            value = ui.confirmAccountPassword,
                            onValueChange = onConfirmAccountPasswordChange,
                            label = confirmAccountPwLabel,
                            visible = showConfirmAccountPw,
                            onToggleVisible = { showConfirmAccountPw = !showConfirmAccountPw },
                            showLabel = stringResource(R.string.auth_show_password, confirmAccountPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, confirmAccountPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            isError = acctConfirmErr != null,
                            supportingText = acctConfirmErr,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )

                        Spacer(Modifier.height(4.dp))
                        Text(
                            stringResource(R.string.auth_ownership_explain),
                            style = MaterialTheme.typography.bodySmall,
                            color = RzColors.SoftCyan,
                        )
                        val ownerValidation = if (ui.ownershipPassword.isNotEmpty()) {
                            AuthValidation.validateOwnershipPassword(ui.ownershipPassword, ui.accountPassword, ui.username)
                        } else null
                        RzPasswordField(
                            value = ui.ownershipPassword,
                            onValueChange = onOwnershipPasswordChange,
                            label = ownershipPwLabel,
                            visible = showOwnershipPw,
                            onToggleVisible = { showOwnershipPw = !showOwnershipPw },
                            showLabel = stringResource(R.string.auth_show_password, ownershipPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, ownershipPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            isError = ownerValidation != null,
                            supportingText = ownerValidation ?: stringResource(R.string.auth_ownership_password_help),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        val ownerConfirmErr = AuthValidation.validateConfirm(
                            ui.ownershipPassword,
                            ui.confirmOwnershipPassword,
                            "Ownership passwords",
                        )
                        RzPasswordField(
                            value = ui.confirmOwnershipPassword,
                            onValueChange = onConfirmOwnershipPasswordChange,
                            label = confirmOwnershipPwLabel,
                            visible = showConfirmOwnershipPw,
                            onToggleVisible = { showConfirmOwnershipPw = !showConfirmOwnershipPw },
                            showLabel = stringResource(R.string.auth_show_password, confirmOwnershipPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, confirmOwnershipPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            isError = ownerConfirmErr != null,
                            supportingText = ownerConfirmErr,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { onSubmitRegister() }),
                        )

                        FeedbackBanner(ui.notice, ui.error)
                        val canRegister = AuthValidation.validateUsername(ui.username) == null &&
                            ui.usernameStatus !is UsernameStatus.Taken &&
                            ui.usernameStatus !is UsernameStatus.Checking &&
                            AuthValidation.validateAccountPassword(ui.accountPassword, ui.username) == null &&
                            ui.accountPassword == ui.confirmAccountPassword &&
                            AuthValidation.validateOwnershipPassword(ui.ownershipPassword, ui.accountPassword, ui.username) == null &&
                            ui.ownershipPassword == ui.confirmOwnershipPassword
                        GlowButton(
                            text = stringResource(R.string.auth_action_register),
                            onClick = onSubmitRegister,
                            loading = ui.busy,
                            enabled = canRegister,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    AuthMode.RECOVER -> {
                        Text(
                            stringResource(R.string.auth_recover_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = RzColors.TextMuted,
                        )
                        RzTextField(
                            value = ui.username,
                            onValueChange = onUsernameChange,
                            label = stringResource(R.string.auth_username),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Ascii,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        RzPasswordField(
                            value = ui.ownershipPassword,
                            onValueChange = onOwnershipPasswordChange,
                            label = ownershipPwLabel,
                            visible = showOwnershipPw,
                            onToggleVisible = { showOwnershipPw = !showOwnershipPw },
                            showLabel = stringResource(R.string.auth_show_password, ownershipPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, ownershipPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        val newAcctErr = if (ui.accountPassword.isNotEmpty()) {
                            AuthValidation.validateAccountPassword(ui.accountPassword, ui.username)
                                ?: if (ui.ownershipPassword.isNotEmpty() && AuthValidation.passwordsMatch(ui.accountPassword, ui.ownershipPassword)) {
                                    "Account password must be different from your ownership password."
                                } else null
                        } else null
                        RzPasswordField(
                            value = ui.accountPassword,
                            onValueChange = onAccountPasswordChange,
                            label = newAccountPwLabel,
                            visible = showAccountPw,
                            onToggleVisible = { showAccountPw = !showAccountPw },
                            showLabel = stringResource(R.string.auth_show_password, newAccountPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, newAccountPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            isError = newAcctErr != null,
                            supportingText = newAcctErr ?: stringResource(R.string.auth_account_password_help),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Next,
                            ),
                        )
                        val newConfirmErr = AuthValidation.validateConfirm(
                            ui.accountPassword,
                            ui.confirmAccountPassword,
                            "New account passwords",
                        )
                        RzPasswordField(
                            value = ui.confirmAccountPassword,
                            onValueChange = onConfirmAccountPasswordChange,
                            label = confirmNewAccountPwLabel,
                            visible = showConfirmAccountPw,
                            onToggleVisible = { showConfirmAccountPw = !showConfirmAccountPw },
                            showLabel = stringResource(R.string.auth_show_password, confirmNewAccountPwLabel),
                            hideLabel = stringResource(R.string.auth_hide_password, confirmNewAccountPwLabel),
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !ui.busy,
                            isError = newConfirmErr != null,
                            supportingText = newConfirmErr,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                autoCorrectEnabled = false,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { onSubmitRecover() }),
                        )
                        FeedbackBanner(ui.notice, ui.error)
                        GlowButton(
                            text = stringResource(R.string.auth_action_recover),
                            onClick = onSubmitRecover,
                            loading = ui.busy,
                            enabled = ui.username.isNotBlank() &&
                                ui.ownershipPassword.isNotEmpty() &&
                                newAcctErr == null &&
                                ui.accountPassword.isNotEmpty() &&
                                ui.accountPassword == ui.confirmAccountPassword,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        LineButton(
                            text = stringResource(R.string.auth_back_to_signin),
                            onClick = { onModeChange(AuthMode.SIGN_IN) },
                            enabled = !ui.busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.signin_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = RzColors.TextMuted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun FeedbackBanner(notice: String?, error: String?) {
    notice?.let {
        Text(
            it,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = RzColors.Success,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    error?.let {
        Text(
            it,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = RzColors.Danger,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * The app icon as the home screen shows it (Evren's monogram on its glow), in the panels'
 * rounded-square shape with the Halo edge and a soft violet glow. Decorative: the name follows.
 */
@Composable
private fun AppMark() {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .size(84.dp)
            .dropShadow(shape, Shadow(radius = 28.dp, color = RzColors.Azure, alpha = 0.35f))
            .clip(shape)
            .border(1.dp, Brush.linearGradient(listOf(RzColors.Cyan.copy(alpha = 0.6f), RzColors.Azure.copy(alpha = 0.6f))), shape),
        contentAlignment = Alignment.Center,
    ) {
        // Adaptive icon layers are 108dp with a 72dp visible zone: scale by 1.5 so the tile shows what a launcher shows.
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, Modifier.requiredSize(126.dp))
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.requiredSize(126.dp))
    }
}
