package app.rankzero.android.feature.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.BuildConfig
import app.rankzero.android.R
import app.rankzero.android.feature.auth.AuthValidation
import app.rankzero.android.feature.auth.PasskeyClient
import app.rankzero.android.feature.auth.PasskeyOutcome
import app.rankzero.android.feature.auth.canUseBiometricAppLock
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.ActiveSessionDto
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.PasskeyInfoDto
import app.rankzero.core.data.network.SettingsRequest
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.data.system.AppLockPreferences
import app.rankzero.core.data.system.AppLockSettings
import app.rankzero.core.data.system.AutoLockTimeout
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.RzSwitch
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.Stepper
import app.rankzero.core.designsystem.component.SystemDialog
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val player: PlayerRepository,
    private val reminders: ReminderScheduler,
    private val passkeys: PasskeyClient,
    private val appLockPrefs: AppLockPreferences,
) : ViewModel() {
    val me = player.me.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val appLock = appLockPrefs.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppLockSettings())

    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    private val _reminderDraft = MutableStateFlow<ReminderDraft?>(null)
    val reminderDraft = _reminderDraft.asStateFlow()
    private var reminderSave: Job? = null

    fun setReminder(hour: Int?) {
        _message.value = null
        _reminderDraft.value = ReminderDraft(hour)
        reminderSave?.cancel()
        reminderSave = viewModelScope.launch {
            delay(REMINDER_SETTLE_MS)
            val s = player.cachedMe()?.settings
            if (s != null) {
                val time = hour?.let { "%02d:00".format(Locale.ROOT, it) }
                val r = player.saveSettings(SettingsRequest(s.goals, s.limitations, s.limitationsNote, s.trainingDays, time, ZoneId.systemDefault().id))
                if (r.isSuccess) reminders.schedule(time) else _message.value = r.exceptionOrNull()?.userMessage()
            }
            _reminderDraft.value = null
        }
    }

    private var exporting = false
    private var deleting = false

    fun export(context: Context) {
        if (exporting) return
        exporting = true
        _message.value = null
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                player.exportData()
                    .onSuccess { json ->
                        val file = SharedFiles.of(appContext).write("rank-zero-export.json") { it.write(json.toByteArray()) }
                        val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.files", file)
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .apply { clipData = ClipData.newRawUri("", uri) }
                        val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { appContext.startActivity(chooser) }
                    }
                    .onFailure { _message.value = it.userMessage() }
            } finally {
                exporting = false
            }
        }
    }

    private val _aiDraft = MutableStateFlow<Boolean?>(null)
    val aiDraft = _aiDraft.asStateFlow()
    private val _personalDraft = MutableStateFlow<Boolean?>(null)
    val personalDraft = _personalDraft.asStateFlow()

    fun setAiTuning(on: Boolean) {
        if (_aiDraft.value != null || _personalDraft.value != null) return
        _message.value = null
        _aiDraft.value = on
        viewModelScope.launch {
            player.setAiTuning(on).onFailure { _message.value = it.userMessage() }
            _aiDraft.value = null
        }
    }

    fun setAiPersonal(on: Boolean) {
        if (_aiDraft.value != null || _personalDraft.value != null) return
        _message.value = null
        _personalDraft.value = on
        viewModelScope.launch {
            player.setAiPersonal(on).onFailure { _message.value = it.userMessage() }
            _personalDraft.value = null
        }
    }

    // ------------------------------------------------------------------ Account & Security

    private val _securityBusy = MutableStateFlow(false)
    val securityBusy = _securityBusy.asStateFlow()
    private val _securityError = MutableStateFlow<String?>(null)
    val securityError = _securityError.asStateFlow()

    private val _passkeysList = MutableStateFlow<List<PasskeyInfoDto>?>(null)
    val passkeysList = _passkeysList.asStateFlow()
    private val _sessionsList = MutableStateFlow<List<ActiveSessionDto>?>(null)
    val sessionsList = _sessionsList.asStateFlow()

    fun clearSecurityError() {
        _securityError.value = null
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch { appLockPrefs.setEnabled(enabled) }
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        viewModelScope.launch { appLockPrefs.setTimeout(timeout) }
    }

    fun loadPasskeys() {
        viewModelScope.launch {
            _securityError.value = null
            player.listPasskeys()
                .onSuccess { _passkeysList.value = it }
                .onFailure { _securityError.value = it.userMessage() }
        }
    }

    fun loadSessions() {
        viewModelScope.launch {
            _securityError.value = null
            player.listSessions()
                .onSuccess { _sessionsList.value = it }
                .onFailure { _securityError.value = it.userMessage() }
        }
    }

    private suspend fun freshReauth(context: Context, scope: String): String? {
        val start = player.reauthStart().getOrElse {
            _securityError.value = it.userMessage()
            return null
        }
        return when (val cred = passkeys.getPasskey(context, start.options)) {
            is PasskeyOutcome.Cancelled -> {
                _securityError.value = "Verification cancelled."
                null
            }
            is PasskeyOutcome.Failure -> {
                _securityError.value = cred.message
                null
            }
            is PasskeyOutcome.Success -> {
                player.reauthFinish(start.challengeId, scope, cred.responseJson).getOrElse {
                    _securityError.value = it.userMessage()
                    null
                }
            }
        }
    }

    fun changeUsername(context: Context, newUsername: String, onSuccess: () -> Unit) {
        if (_securityBusy.value) return
        val rule = AuthValidation.checkUsername(newUsername)
        if (rule is AuthValidation.RuleResult.Invalid) {
            _securityError.value = rule.message
            return
        }
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                val grant = freshReauth(context, "change_username") ?: return@launch
                player.changeUsername(newUsername, grant)
                    .onSuccess {
                        _message.value = "Username updated to $newUsername."
                        onSuccess()
                    }
                    .onFailure { _securityError.value = it.userMessage() }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    fun addPasskey(context: Context) {
        if (_securityBusy.value) return
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                val grant = freshReauth(context, "add_passkey") ?: return@launch
                val start = player.addPasskeyStart(grant).getOrElse {
                    _securityError.value = it.userMessage()
                    return@launch
                }
                when (val cred = passkeys.createPasskey(context, start.options)) {
                    is PasskeyOutcome.Cancelled -> _securityError.value = "Adding passkey cancelled."
                    is PasskeyOutcome.Failure -> _securityError.value = cred.message
                    is PasskeyOutcome.Success -> {
                        player.addPasskeyFinish(start.challengeId, cred.responseJson)
                            .onSuccess {
                                _message.value = "New passkey added."
                                loadPasskeys()
                            }
                            .onFailure { _securityError.value = it.userMessage() }
                    }
                }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    fun removePasskey(context: Context, passkeyId: String) {
        if (_securityBusy.value) return
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                val grant = freshReauth(context, "remove_passkey") ?: return@launch
                player.removePasskey(passkeyId, grant)
                    .onSuccess {
                        _message.value = "Passkey removed."
                        loadPasskeys()
                    }
                    .onFailure { _securityError.value = it.userMessage() }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    fun revokeSession(sessionId: String) {
        if (_securityBusy.value) return
        _securityBusy.value = true
        _securityError.value = null
        viewModelScope.launch {
            try {
                player.revokeSession(sessionId)
                    .onSuccess {
                        _message.value = "Session signed out."
                        loadSessions()
                    }
                    .onFailure { _securityError.value = it.userMessage() }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    fun revokeOtherSessions() {
        if (_securityBusy.value) return
        _securityBusy.value = true
        _securityError.value = null
        viewModelScope.launch {
            try {
                player.revokeOtherSessions()
                    .onSuccess { count ->
                        _message.value = if (count == 0) "No other active sessions." else "Signed out of $count other session${if (count == 1) "" else "s"}."
                        loadSessions()
                    }
                    .onFailure { _securityError.value = it.userMessage() }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    fun regenerateRecoveryKey(context: Context) {
        if (_securityBusy.value) return
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                val grant = freshReauth(context, "regenerate_recovery_key") ?: return@launch
                // PlayerRepository automatically presents the new 32-char recovery key in RecoveryKeyScreen.
                player.regenerateRecoveryKey(grant)
                    .onFailure { _securityError.value = it.userMessage() }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    fun deleteAccountWithPasskey(context: Context, onResult: (Boolean) -> Unit = {}) {
        if (deleting) return
        deleting = true
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                val grant = freshReauth(context, "delete_account") ?: run {
                    onResult(false)
                    return@launch
                }
                player.deleteAccount(grant)
                    .onSuccess {
                        reminders.cancel()
                        onResult(true)
                    }
                    .onFailure {
                        _securityError.value = it.userMessage()
                        onResult(false)
                    }
            } finally {
                deleting = false
                _securityBusy.value = false
            }
        }
    }

    private val _signOut = MutableStateFlow(SignOutStep.IDLE)
    val signOutStep = _signOut.asStateFlow()

    fun signOut(dropUnsaved: Boolean = false) {
        if (_signOut.value == SignOutStep.SAVING) return
        _message.value = null
        _signOut.value = SignOutStep.SAVING
        viewModelScope.launch {
            if (dropUnsaved || player.saveBeforeSignOut()) {
                reminders.cancel()
                player.signOut()
            } else {
                _signOut.value = SignOutStep.UNSAVED
            }
        }
    }

    fun staySignedIn() {
        _signOut.value = SignOutStep.IDLE
    }
}

enum class SignOutStep { IDLE, SAVING, UNSAVED }

data class ReminderDraft(val hour: Int?)

private const val REMINDER_SETTLE_MS = 800L

@Composable
fun SettingsScreen(vm: SettingsViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val appLock by vm.appLock.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val reminderDraft by vm.reminderDraft.collectAsStateWithLifecycle()
    val aiDraft by vm.aiDraft.collectAsStateWithLifecycle()
    val personalDraft by vm.personalDraft.collectAsStateWithLifecycle()
    val signOutStep by vm.signOutStep.collectAsStateWithLifecycle()
    val securityBusy by vm.securityBusy.collectAsStateWithLifecycle()
    val securityError by vm.securityError.collectAsStateWithLifecycle()
    val passkeysList by vm.passkeysList.collectAsStateWithLifecycle()
    val sessionsList by vm.sessionsList.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val biometricSupported = remember(context) { canUseBiometricAppLock(context) }

    var notificationsOn by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        notificationsOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose {}
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
    var asked by remember { mutableStateOf(false) }

    SettingsContent(
        me = me,
        appLock = appLock,
        biometricSupported = biometricSupported,
        message = message,
        reminderDraft = reminderDraft,
        aiDraft = aiDraft,
        personalDraft = personalDraft,
        notificationsBlocked = !notificationsOn,
        onOpenNotificationSettings = {
            try {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            } catch (_: ActivityNotFoundException) {
                runCatching {
                    context.startActivity(
                        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            .setData(Uri.fromParts("package", context.packageName, null)),
                    )
                }
            }
        },
        onSetReminder = { hour ->
            if (hour != null && !notificationsOn && !asked && Build.VERSION.SDK_INT >= 33) {
                asked = true
                askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            vm.setReminder(hour)
        },
        onSetAiTuning = { vm.setAiTuning(it) },
        onSetAiPersonal = { vm.setAiPersonal(it) },
        onExport = { vm.export(context) },
        onSignOut = { vm.signOut() },
        onDelete = { onResult -> vm.deleteAccountWithPasskey(context, onResult) },
        securityBusy = securityBusy,
        securityError = securityError,
        onClearSecurityError = vm::clearSecurityError,
        passkeysList = passkeysList,
        sessionsList = sessionsList,
        onLoadPasskeys = vm::loadPasskeys,
        onAddPasskey = { vm.addPasskey(context) },
        onRemovePasskey = { vm.removePasskey(context, it) },
        onLoadSessions = vm::loadSessions,
        onRevokeSession = vm::revokeSession,
        onRevokeOtherSessions = vm::revokeOtherSessions,
        onChangeUsername = { name, onOk -> vm.changeUsername(context, name, onOk) },
        onRegenerateRecoveryKey = { vm.regenerateRecoveryKey(context) },
        onSetBiometricLock = vm::setBiometricLockEnabled,
        onSetAutoLockTimeout = vm::setAutoLockTimeout,
        signOutStep = signOutStep,
        onSignOutAnyway = { vm.signOut(dropUnsaved = true) },
        onStaySignedIn = vm::staySignedIn,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsContent(
    me: MeDto?,
    message: String?,
    onSetReminder: (Int?) -> Unit,
    onSetAiTuning: (Boolean) -> Unit,
    onExport: () -> Unit,
    onSignOut: () -> Unit,
    onDelete: (onResult: (Boolean) -> Unit) -> Unit,
    appLock: AppLockSettings = AppLockSettings(),
    biometricSupported: Boolean = false,
    reminderDraft: ReminderDraft? = null,
    notificationsBlocked: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
    aiDraft: Boolean? = null,
    onSetAiPersonal: (Boolean) -> Unit = {},
    personalDraft: Boolean? = null,
    openInfo: String? = null,
    securityBusy: Boolean = false,
    securityError: String? = null,
    onClearSecurityError: () -> Unit = {},
    passkeysList: List<PasskeyInfoDto>? = null,
    sessionsList: List<ActiveSessionDto>? = null,
    onLoadPasskeys: () -> Unit = {},
    onAddPasskey: () -> Unit = {},
    onRemovePasskey: (String) -> Unit = {},
    onLoadSessions: () -> Unit = {},
    onRevokeSession: (String) -> Unit = {},
    onRevokeOtherSessions: () -> Unit = {},
    onChangeUsername: (String, () -> Unit) -> Unit = { _, _ -> },
    onRegenerateRecoveryKey: () -> Unit = {},
    onSetBiometricLock: (Boolean) -> Unit = {},
    onSetAutoLockTimeout: (AutoLockTimeout) -> Unit = {},
    signOutStep: SignOutStep = SignOutStep.IDLE,
    onSignOutAnyway: () -> Unit = {},
    onStaySignedIn: () -> Unit = {},
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmRegenKey by remember { mutableStateOf(false) }
    var showChangeUsername by remember { mutableStateOf(false) }
    var showPasskeys by remember { mutableStateOf(false) }
    var showSessions by remember { mutableStateOf(false) }
    var confirmAi by remember { mutableStateOf(false) }
    var confirmPersonal by remember { mutableStateOf(false) }

    val accountLabel = me?.username ?: me?.profile?.username
    val saved = me?.settings?.reminderTime?.substringBefore(":")?.toIntOrNull()
    val reminder = if (reminderDraft != null) reminderDraft.hour else saved

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenHeader(stringResource(R.string.tab_settings))

        SettingsWindow(stringResource(R.string.settings_section_reminders)) {
            val title = stringResource(R.string.settings_reminders)
            SettingRow(title, info = stringResource(R.string.settings_reminder_hint), openInfo = openInfo, namedControl = true) {
                RzSwitch(reminder != null, { on -> onSetReminder(if (on) saved ?: 18 else null) }, Modifier.semantics { contentDescription = title })
            }
            if (reminder != null) {
                Divider()
                SettingRow(stringResource(R.string.settings_reminder_time)) {
                    Stepper(reminder, { onSetReminder(it) }, stringResource(R.string.a11y_hour_earlier), stringResource(R.string.a11y_hour_later), min = 5, max = 22, text = "$reminder:00", compact = true)
                }
                if (notificationsBlocked) {
                    Column(Modifier.padding(top = 4.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.settings_notifications_off), style = MaterialTheme.typography.bodyMedium, color = RzColors.Warning)
                        LineButton(stringResource(R.string.settings_notifications_allow), onOpenNotificationSettings, Modifier.fillMaxWidth())
                    }
                }
            }
        }

        if (me?.aiAvailable == true || me?.settings?.aiTuning == true) {
            val on = aiDraft ?: (me.settings?.aiTuning == true)
            val personal = personalDraft ?: (on && me.settings?.aiPersonal == true)
            val aiTitle = stringResource(R.string.settings_ai_row)
            val personalTitle = stringResource(R.string.settings_ai_personal_title)
            SettingsWindow(stringResource(R.string.settings_section_ai)) {
                SettingRow(aiTitle, info = stringResource(R.string.settings_ai_body), openInfo = openInfo, namedControl = true) {
                    RzSwitch(on, { if (it) confirmAi = true else onSetAiTuning(false) }, Modifier.semantics { contentDescription = aiTitle })
                }
                Divider()
                SettingRow(
                    personalTitle,
                    info = stringResource(if (on) R.string.settings_ai_personal_body else R.string.settings_ai_personal_needs),
                    openInfo = openInfo,
                    titleColor = if (on) RzColors.TextPrimary else RzColors.TextFaint,
                    namedControl = true,
                ) {
                    RzSwitch(
                        personal,
                        { if (it) confirmPersonal = true else onSetAiPersonal(false) },
                        Modifier.semantics { contentDescription = personalTitle },
                        enabled = on && aiDraft == null,
                    )
                }
                if (aiDraft != null || personalDraft != null) {
                    Text(stringResource(R.string.settings_saving), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
                }
            }
        }

        SettingsWindow(stringResource(R.string.settings_data)) {
            val privacy = stringResource(R.string.settings_privacy) + " " + stringResource(R.string.settings_privacy_more) +
                if (me?.aiAvailable == true) " " + stringResource(R.string.settings_privacy_ai) else ""
            SettingRow(stringResource(R.string.settings_privacy_row), info = privacy, openInfo = openInfo)
            Divider()
            SettingRow(stringResource(R.string.settings_export), onClick = onExport) { Chevron() }
        }

        SettingsWindow(stringResource(R.string.settings_account_security)) {
            if (!accountLabel.isNullOrBlank()) {
                Text(
                    stringResource(R.string.settings_signed_in_as, accountLabel),
                    Modifier.padding(bottom = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.TextMuted,
                )
                Divider()
            }
            SettingRow(stringResource(R.string.settings_change_username), onClick = { onClearSecurityError(); showChangeUsername = true }) { Chevron() }
            Divider()
            SettingRow(
                stringResource(R.string.settings_passkeys_row),
                info = stringResource(R.string.settings_passkeys_sync_note),
                openInfo = openInfo,
                onClick = { onClearSecurityError(); onLoadPasskeys(); showPasskeys = true },
            ) {
                if ((me?.passkeyCount ?: 0) > 0) {
                    Text("${me?.passkeyCount}", style = MaterialTheme.typography.labelSmall, color = RzColors.SoftCyan)
                }
                Chevron()
            }
            Divider()
            SettingRow(
                stringResource(R.string.settings_sessions_row),
                onClick = { onClearSecurityError(); onLoadSessions(); showSessions = true },
            ) { Chevron() }
            Divider()
            SettingRow(
                stringResource(R.string.settings_recovery_key_row),
                info = stringResource(R.string.settings_recovery_key_info),
                openInfo = openInfo,
                onClick = { onClearSecurityError(); confirmRegenKey = true },
            ) {
                Text(
                    stringResource(if (me?.recoveryKeyConfirmed == true) R.string.settings_recovery_confirmed else R.string.settings_recovery_active),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (me?.recoveryKeyConfirmed == true) RzColors.Success else RzColors.Warning,
                )
                Chevron()
            }
            if (biometricSupported) {
                Divider()
                val lockTitle = stringResource(R.string.settings_app_lock)
                SettingRow(lockTitle, info = stringResource(R.string.settings_app_lock_info), openInfo = openInfo, namedControl = true) {
                    RzSwitch(
                        checked = appLock.enabled,
                        onCheckedChange = onSetBiometricLock,
                        modifier = Modifier.semantics { contentDescription = lockTitle },
                    )
                }
                if (appLock.enabled) {
                    Text(
                        stringResource(R.string.settings_auto_lock_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = RzColors.TextMuted,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        AutoLockTimeout.entries.forEach { option ->
                            RzChip(
                                text = option.label,
                                selected = appLock.timeout == option,
                                onClick = { onSetAutoLockTimeout(option) },
                                role = Role.RadioButton,
                            )
                        }
                    }
                }
            }
            Divider()
            SettingRow(stringResource(R.string.settings_signout), onClick = onSignOut) { Chevron() }
            if (signOutStep == SignOutStep.SAVING) {
                Text(
                    stringResource(R.string.settings_signout_saving),
                    Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.labelSmall,
                    color = RzColors.Cyan,
                )
            }
            Divider()
            SettingRow(
                stringResource(R.string.settings_delete),
                titleColor = RzColors.Danger,
                onClick = { onClearSecurityError(); confirmDelete = true },
            ) { Chevron(RzColors.Danger) }
        }

        message?.let { Text(it, color = RzColors.Cyan) }
        securityError?.let { if (!showChangeUsername && !showPasskeys && !showSessions && !confirmDelete && !confirmRegenKey) Text(it, color = RzColors.Danger) }
        Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
    }

    if (confirmAi) {
        SystemDialog(
            onDismiss = { confirmAi = false },
            title = stringResource(R.string.settings_ai_confirm),
            text = stringResource(R.string.settings_ai_body),
            confirmLabel = stringResource(R.string.settings_turn_on),
            onConfirm = { confirmAi = false; onSetAiTuning(true) },
            dismissLabel = stringResource(R.string.action_cancel),
        )
    }
    if (confirmPersonal) {
        SystemDialog(
            onDismiss = { confirmPersonal = false },
            title = stringResource(R.string.settings_ai_personal_confirm),
            text = stringResource(R.string.settings_ai_personal_body),
            confirmLabel = stringResource(R.string.settings_turn_on),
            onConfirm = { confirmPersonal = false; onSetAiPersonal(true) },
            dismissLabel = stringResource(R.string.action_cancel),
        )
    }
    if (signOutStep == SignOutStep.UNSAVED) {
        SystemDialog(
            onDismiss = onStaySignedIn,
            title = stringResource(R.string.settings_signout_unsaved_title),
            text = stringResource(R.string.settings_signout_unsaved),
            confirmLabel = stringResource(R.string.settings_signout_anyway),
            onConfirm = onSignOutAnyway,
            destructive = true,
            dismissLabel = stringResource(R.string.settings_signout_stay),
        )
    }
    if (showChangeUsername) {
        ChangeUsernameDialog(
            currentUsername = accountLabel.orEmpty(),
            busy = securityBusy,
            error = securityError,
            onDismiss = { showChangeUsername = false; onClearSecurityError() },
            onSubmit = { newName -> onChangeUsername(newName) { showChangeUsername = false } },
        )
    }
    if (showPasskeys) {
        PasskeysDialog(
            passkeys = passkeysList,
            busy = securityBusy,
            error = securityError,
            onAdd = onAddPasskey,
            onRemove = onRemovePasskey,
            onDismiss = { showPasskeys = false; onClearSecurityError() },
        )
    }
    if (showSessions) {
        SessionsDialog(
            sessions = sessionsList,
            busy = securityBusy,
            error = securityError,
            onRevokeOne = onRevokeSession,
            onRevokeOthers = onRevokeOtherSessions,
            onDismiss = { showSessions = false; onClearSecurityError() },
        )
    }
    if (confirmRegenKey) {
        SystemDialog(
            onDismiss = { if (!securityBusy) { confirmRegenKey = false; onClearSecurityError() } },
            title = stringResource(R.string.settings_regen_key_title),
            text = stringResource(R.string.settings_regen_key_body),
            confirmLabel = stringResource(R.string.settings_regen_key_confirm),
            confirmEnabled = !securityBusy,
            onConfirm = {
                confirmRegenKey = false
                onRegenerateRecoveryKey()
            },
            dismissLabel = stringResource(R.string.action_cancel),
        ) {
            securityError?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
        }
    }
    if (confirmDelete) {
        SystemDialog(
            onDismiss = { if (!securityBusy) { confirmDelete = false; onClearSecurityError() } },
            title = stringResource(R.string.settings_delete),
            text = stringResource(R.string.settings_delete_confirm),
            confirmLabel = stringResource(R.string.settings_delete_confirm_btn),
            confirmEnabled = !securityBusy,
            onConfirm = {
                onDelete { ok -> if (ok) confirmDelete = false }
            },
            destructive = true,
            dismissLabel = stringResource(R.string.action_cancel),
        ) {
            securityError?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun ChangeUsernameDialog(
    currentUsername: String,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(currentUsername) }
    val rule = if (draft.isNotEmpty()) AuthValidation.checkUsername(draft) else null
    val invalidMsg = (rule as? AuthValidation.RuleResult.Invalid)?.message
    val valid = rule is AuthValidation.RuleResult.Valid && draft != currentUsername

    SystemDialog(
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.settings_change_username),
        text = stringResource(R.string.settings_change_username_body),
        confirmLabel = stringResource(R.string.settings_verify_and_save),
        confirmEnabled = !busy && valid,
        onConfirm = { onSubmit(draft) },
        dismissLabel = stringResource(R.string.action_cancel),
    ) {
        RzTextField(
            value = draft,
            onValueChange = { draft = it.replace("\n", "").take(AuthValidation.USERNAME_MAX) },
            label = stringResource(R.string.auth_username),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            isError = invalidMsg != null,
            supportingText = invalidMsg ?: stringResource(R.string.auth_username_help),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        )
        error?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun PasskeysDialog(
    passkeys: List<PasskeyInfoDto>?,
    busy: Boolean,
    error: String?,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val canRemove = (passkeys?.size ?: 0) > 1
    SystemDialog(
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.settings_passkeys_row),
        text = stringResource(R.string.settings_passkeys_sync_note),
        confirmLabel = stringResource(R.string.settings_add_passkey),
        confirmEnabled = !busy,
        onConfirm = onAdd,
        dismissLabel = stringResource(R.string.action_close),
    ) {
        when {
            passkeys == null -> Text(stringResource(R.string.settings_loading), style = MaterialTheme.typography.bodySmall, color = RzColors.TextMuted)
            passkeys.isEmpty() -> Text(stringResource(R.string.settings_passkeys_empty), style = MaterialTheme.typography.bodySmall, color = RzColors.TextMuted)
            else -> passkeys.forEach { pk ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(RzColors.Panel)
                        .border(1.dp, RzColors.Line, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(pk.label, style = MaterialTheme.typography.titleSmall, color = RzColors.TextPrimary)
                        val kind = if (pk.backedUp) "Synced passkey" else "Device-bound passkey"
                        Text("$kind · Added ${shortDate(pk.createdAt)}", style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted)
                    }
                    TextButton(onClick = { onRemove(pk.id) }, enabled = canRemove && !busy) {
                        Text(
                            stringResource(R.string.settings_remove),
                            color = if (canRemove && !busy) RzColors.Danger else RzColors.TextFaint,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
        if (passkeys != null && !canRemove) {
            Text(stringResource(R.string.settings_last_passkey_hint), style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted)
        }
        error?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun SessionsDialog(
    sessions: List<ActiveSessionDto>?,
    busy: Boolean,
    error: String?,
    onRevokeOne: (String) -> Unit,
    onRevokeOthers: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hasOthers = (sessions?.count { !it.current } ?: 0) > 0
    SystemDialog(
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.settings_sessions_row),
        text = stringResource(R.string.settings_sessions_subtitle),
        confirmLabel = stringResource(R.string.settings_signout_others),
        confirmEnabled = !busy && hasOthers,
        onConfirm = onRevokeOthers,
        dismissLabel = stringResource(R.string.action_close),
    ) {
        when {
            sessions == null -> Text(stringResource(R.string.settings_loading), style = MaterialTheme.typography.bodySmall, color = RzColors.TextMuted)
            else -> sessions.forEach { s ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(RzColors.Panel)
                        .border(1.dp, if (s.current) RzColors.Cyan.copy(alpha = 0.45f) else RzColors.Line, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val badge = if (s.current) " · This device" else ""
                        Text("${s.deviceName}$badge", style = MaterialTheme.typography.titleSmall, color = RzColors.TextPrimary)
                        val place = s.countryCode?.let { "$it · " }.orEmpty()
                        Text("${place}Active ${shortDate(s.lastUsedAt)}", style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted)
                    }
                    if (!s.current) {
                        TextButton(onClick = { onRevokeOne(s.sessionId) }, enabled = !busy) {
                            Text(stringResource(R.string.settings_signout), color = RzColors.Danger, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        error?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
    }
}

private val DateFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK)

private fun shortDate(epochMs: Long): String =
    runCatching { Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).toLocalDate().format(DateFmt) }
        .getOrDefault("recently")

private val RowsPadding = 16.dp

@Composable
private fun SettingsWindow(label: String, content: @Composable ColumnScope.() -> Unit) =
    SystemWindow(label = label, emphasis = false, contentPadding = RowsPadding) { Column(content = content) }

@Composable
private fun SettingRow(
    title: String,
    info: String? = null,
    openInfo: String? = null,
    titleColor: Color = RzColors.TextPrimary,
    onClick: (() -> Unit)? = null,
    namedControl: Boolean = false,
    control: @Composable () -> Unit = {},
) {
    var open by rememberSaveable(title) { mutableStateOf(title == openInfo) }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(if (onClick != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    Modifier.weight(1f, fill = false).then(if (namedControl) Modifier.clearAndSetSemantics {} else Modifier),
                    style = MaterialTheme.typography.titleSmall,
                    color = titleColor,
                )
                if (info != null) InfoButton(title, open) { open = !open }
            }
            control()
        }
        AnimatedVisibility(open && info != null) {
            Text(info.orEmpty(), Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
        }
    }
}

@Composable
private fun InfoButton(title: String, open: Boolean, onToggle: () -> Unit) {
    val label = stringResource(R.string.settings_info, title)
    val state = stringResource(if (open) R.string.a11y_expanded else R.string.a11y_collapsed)
    Box(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics {
                contentDescription = label
                stateDescription = state
            },
        contentAlignment = Alignment.Center,
    ) {
        RzIconView(RzIcon.INFO, if (open) RzColors.Cyan else RzColors.TextMuted, size = 18.dp)
    }
}

@Composable
private fun Chevron(tint: Color = RzColors.TextMuted) = RzIconView(RzIcon.CHEVRON, tint, size = 18.dp)

@Composable
private fun Divider() = Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(RzColors.Hairline))
