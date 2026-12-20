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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.core.data.files.SharedFiles
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.SettingsRequest
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.RzPasswordField
import app.rankzero.core.designsystem.component.RzSwitch
import app.rankzero.core.designsystem.component.Stepper
import app.rankzero.core.designsystem.component.SystemDialog
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.ZoneId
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
class SettingsViewModel @Inject constructor(private val player: PlayerRepository, private val reminders: ReminderScheduler) : ViewModel() {
    val me = player.me.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    /** The reminder as shown while a change is on its way to the server; null = show the saved one. */
    private val _reminderDraft = MutableStateFlow<ReminderDraft?>(null)
    val reminderDraft = _reminderDraft.asStateFlow()
    private var reminderSave: Job? = null

    /**
     * The new time shows at once. The save waits until the +/- taps settle, so a run of taps is
     * one request, and a newer tap cancels an older save. If the save fails, the saved time comes back.
     */
    fun setReminder(hour: Int?) {
        _message.value = null
        _reminderDraft.value = ReminderDraft(hour)
        reminderSave?.cancel()
        reminderSave = viewModelScope.launch {
            delay(REMINDER_SETTLE_MS)
            val s = player.cachedMe()?.settings
            if (s != null) {
                val time = hour?.let { "%02d:00".format(Locale.ROOT, it) } // Latin digits in every locale
                // The phone's zone, not the saved one: settings never move the server back to an old zone.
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

    /** The AI switch as tapped, while the server records the choice; null = show the saved one. */
    private val _aiDraft = MutableStateFlow<Boolean?>(null)
    val aiDraft = _aiDraft.asStateFlow()

    /** The Personalisation switch as tapped, while the server records it; null = show the saved one. */
    private val _personalDraft = MutableStateFlow<Boolean?>(null)
    val personalDraft = _personalDraft.asStateFlow()

    /** The switch moves at once with a "Saving…" line; it goes back if the server can't record it. */
    fun setAiTuning(on: Boolean) {
        if (_aiDraft.value != null || _personalDraft.value != null) return // one change at a time
        _message.value = null
        _aiDraft.value = on
        viewModelScope.launch {
            player.setAiTuning(on).onFailure { _message.value = it.userMessage() }
            _aiDraft.value = null
        }
    }

    /** Like [setAiTuning], for Personalisation (only while System tuning is on). */
    fun setAiPersonal(on: Boolean) {
        if (_aiDraft.value != null || _personalDraft.value != null) return
        _message.value = null
        _personalDraft.value = on
        viewModelScope.launch {
            player.setAiPersonal(on).onFailure { _message.value = it.userMessage() }
            _personalDraft.value = null
        }
    }

    private val _securityBusy = MutableStateFlow(false)
    val securityBusy = _securityBusy.asStateFlow()
    private val _securityError = MutableStateFlow<String?>(null)
    val securityError = _securityError.asStateFlow()

    fun clearSecurityError() {
        _securityError.value = null
    }

    fun delete(ownershipPassword: String? = null, onResult: (Boolean) -> Unit = {}) {
        if (deleting) return
        deleting = true
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                player.deleteAccount(ownershipPassword)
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

    fun changeAccountPassword(ownershipPassword: String, newAccountPassword: String, successMessage: String, onSuccess: () -> Unit) {
        if (_securityBusy.value) return
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                player.changeAccountPassword(ownershipPassword, newAccountPassword)
                    .onSuccess {
                        _message.value = successMessage
                        onSuccess()
                    }
                    .onFailure { _securityError.value = it.userMessage() }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    fun changeOwnershipPassword(
        currentOwnershipPassword: String,
        accountPassword: String,
        newOwnershipPassword: String,
        successMessage: String,
        onSuccess: () -> Unit,
    ) {
        if (_securityBusy.value) return
        _securityBusy.value = true
        _securityError.value = null
        _message.value = null
        viewModelScope.launch {
            try {
                player.changeOwnershipPassword(currentOwnershipPassword, accountPassword, newOwnershipPassword)
                    .onSuccess {
                        _message.value = successMessage
                        onSuccess()
                    }
                    .onFailure { _securityError.value = it.userMessage() }
            } finally {
                _securityBusy.value = false
            }
        }
    }

    private val _signOut = MutableStateFlow(SignOutStep.IDLE)
    val signOutStep = _signOut.asStateFlow()

    /**
     * Signing out clears this phone, so training not yet sent goes first. If some can't be sent
     * (offline), the Challenger is asked; [dropUnsaved] is their "sign out anyway".
     */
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

/** Sign-out: nothing happening, sending training still on the phone, or asking before deleting it. */
enum class SignOutStep { IDLE, SAVING, UNSAVED }

/** A reminder change not saved yet: [hour] null means off. */
data class ReminderDraft(val hour: Int?)

private const val REMINDER_SETTLE_MS = 800L

@Composable
fun SettingsScreen(vm: SettingsViewModel = hiltViewModel()) {
    val me by vm.me.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val reminderDraft by vm.reminderDraft.collectAsStateWithLifecycle()
    val aiDraft by vm.aiDraft.collectAsStateWithLifecycle()
    val personalDraft by vm.personalDraft.collectAsStateWithLifecycle()
    val signOutStep by vm.signOutStep.collectAsStateWithLifecycle()
    val securityBusy by vm.securityBusy.collectAsStateWithLifecycle()
    val securityError by vm.securityError.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pwUpdated = stringResource(R.string.settings_password_updated)
    val ownerPwUpdated = stringResource(R.string.settings_ownership_password_updated)
    // Checked again each time the screen comes back, e.g. from the phone's notification settings.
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
            // A reminder needs notifications: ask once (Android 13+), like onboarding does.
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
        onDelete = { ownershipPw, onResult -> vm.delete(ownershipPw, onResult) },
        securityBusy = securityBusy,
        securityError = securityError,
        onClearSecurityError = vm::clearSecurityError,
        onChangeAccountPassword = { ownerPw, newPw, onSuccess ->
            vm.changeAccountPassword(ownerPw, newPw, pwUpdated, onSuccess)
        },
        onChangeOwnershipPassword = { curOwnerPw, acctPw, newOwnerPw, onSuccess ->
            vm.changeOwnershipPassword(curOwnerPw, acctPw, newOwnerPw, ownerPwUpdated, onSuccess)
        },
        signOutStep = signOutStep,
        onSignOutAnyway = { vm.signOut(dropUnsaved = true) },
        onStaySignedIn = vm::staySignedIn,
    )
}

/** Settings drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun SettingsContent(
    me: MeDto?,
    message: String?,
    onSetReminder: (Int?) -> Unit,
    onSetAiTuning: (Boolean) -> Unit,
    onExport: () -> Unit,
    onSignOut: () -> Unit,
    onDelete: (ownershipPassword: String?, onResult: (Boolean) -> Unit) -> Unit,
    reminderDraft: ReminderDraft? = null,
    notificationsBlocked: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
    aiDraft: Boolean? = null,
    onSetAiPersonal: (Boolean) -> Unit = {},
    personalDraft: Boolean? = null,
    openInfo: String? = null, // a row title whose description starts open (screenshots)
    securityBusy: Boolean = false,
    securityError: String? = null,
    onClearSecurityError: () -> Unit = {},
    onChangeAccountPassword: (ownershipPassword: String, newAccountPassword: String, onSuccess: () -> Unit) -> Unit = { _, _, _ -> },
    onChangeOwnershipPassword: (currentOwnershipPassword: String, accountPassword: String, newOwnershipPassword: String, onSuccess: () -> Unit) -> Unit = { _, _, _, _ -> },
    signOutStep: SignOutStep = SignOutStep.IDLE,
    onSignOutAnyway: () -> Unit = {},
    onStaySignedIn: () -> Unit = {},
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteOwnershipPw by remember { mutableStateOf("") }
    var showDeleteOwnerPw by remember { mutableStateOf(false) }
    var showChangeAcctPw by remember { mutableStateOf(false) }
    var showChangeOwnerPw by remember { mutableStateOf(false) }
    var confirmAi by remember { mutableStateOf(false) }
    var confirmPersonal by remember { mutableStateOf(false) }
    val isPasswordAuth = me?.authMethod == "password"
    val accountLabel = me?.accountUsername ?: me?.profile?.username ?: me?.email
    val saved = me?.settings?.reminderTime?.substringBefore(":")?.toIntOrNull()
    val reminder = if (reminderDraft != null) reminderDraft.hour else saved
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
        // Opt-in AI. Shown only where AI is live, or while it is still on so it can always be switched off.
        if (me?.aiAvailable == true || me?.settings?.aiTuning == true) {
            val on = aiDraft ?: (me.settings?.aiTuning == true)
            // Personalisation needs System tuning; switching tuning off switches it off too (the server does the same).
            val personal = personalDraft ?: (on && me.settings?.aiPersonal == true)
            val aiTitle = stringResource(R.string.settings_ai_row)
            val personalTitle = stringResource(R.string.settings_ai_personal_title)
            SettingsWindow(stringResource(R.string.settings_section_ai)) {
                SettingRow(aiTitle, info = stringResource(R.string.settings_ai_body), openInfo = openInfo, namedControl = true) {
                    // Turning it on sends data to the AI provider, so it asks first with the full note.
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
                if (aiDraft != null || personalDraft != null) Text(stringResource(R.string.settings_saving), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
            }
        }
        SettingsWindow(stringResource(R.string.settings_data)) {
            val privacy = stringResource(R.string.settings_privacy) + " " + stringResource(R.string.settings_privacy_more) +
                if (me?.aiAvailable == true) " " + stringResource(R.string.settings_privacy_ai) else ""
            SettingRow(stringResource(R.string.settings_privacy_row), info = privacy, openInfo = openInfo)
            Divider()
            SettingRow(stringResource(R.string.settings_export), onClick = onExport) { Chevron() }
        }
        SettingsWindow(stringResource(R.string.settings_account)) {
            if (!accountLabel.isNullOrBlank()) {
                Text(
                    stringResource(R.string.settings_signed_in_as, accountLabel),
                    Modifier.padding(bottom = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.TextMuted,
                )
                Divider()
            }
            if (isPasswordAuth) {
                SettingRow(stringResource(R.string.settings_change_password), onClick = { onClearSecurityError(); showChangeAcctPw = true }) { Chevron() }
                Divider()
                SettingRow(stringResource(R.string.settings_change_ownership_password), onClick = { onClearSecurityError(); showChangeOwnerPw = true }) { Chevron() }
                Divider()
            }
            SettingRow(stringResource(R.string.settings_signout), onClick = onSignOut) { Chevron() }
            if (signOutStep == SignOutStep.SAVING) {
                Text(
                    stringResource(R.string.settings_signout_saving),
                    Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, // said when it appears
                    style = MaterialTheme.typography.labelSmall,
                    color = RzColors.Cyan,
                )
            }
            Divider()
            SettingRow(
                stringResource(R.string.settings_delete),
                titleColor = RzColors.Danger,
                onClick = {
                    onClearSecurityError()
                    deleteOwnershipPw = ""
                    showDeleteOwnerPw = false
                    confirmDelete = true
                },
            ) { Chevron(RzColors.Danger) }
        }
        message?.let { Text(it, color = RzColors.Cyan) }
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
        // Offline training lives only on this phone until it syncs; signing out would delete it.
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
    if (showChangeAcctPw) {
        ChangeAccountPasswordDialog(
            username = accountLabel.orEmpty(),
            busy = securityBusy,
            error = securityError,
            onDismiss = { showChangeAcctPw = false; onClearSecurityError() },
            onSubmit = { ownerPw, newPw -> onChangeAccountPassword(ownerPw, newPw) { showChangeAcctPw = false } },
        )
    }
    if (showChangeOwnerPw) {
        ChangeOwnershipPasswordDialog(
            username = accountLabel.orEmpty(),
            busy = securityBusy,
            error = securityError,
            onDismiss = { showChangeOwnerPw = false; onClearSecurityError() },
            onSubmit = { curOwnerPw, acctPw, newOwnerPw ->
                onChangeOwnershipPassword(curOwnerPw, acctPw, newOwnerPw) { showChangeOwnerPw = false }
            },
        )
    }
    if (confirmDelete) {
        SystemDialog(
            onDismiss = {
                if (!securityBusy) {
                    confirmDelete = false
                    deleteOwnershipPw = ""
                    onClearSecurityError()
                }
            },
            title = if (isPasswordAuth) stringResource(R.string.settings_delete) else null,
            text = stringResource(R.string.settings_delete_confirm),
            confirmLabel = stringResource(R.string.settings_delete),
            confirmEnabled = !securityBusy && (!isPasswordAuth || deleteOwnershipPw.isNotEmpty()),
            onConfirm = {
                onDelete(if (isPasswordAuth) deleteOwnershipPw else null) { ok ->
                    if (ok) {
                        confirmDelete = false
                        deleteOwnershipPw = ""
                    }
                }
            },
            destructive = true,
            dismissLabel = stringResource(R.string.action_cancel),
        ) {
            if (isPasswordAuth) {
                val deletePwLabel = stringResource(R.string.auth_ownership_password)
                Text(
                    stringResource(R.string.settings_delete_ownership_prompt),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.SoftCyan,
                )
                RzPasswordField(
                    value = deleteOwnershipPw,
                    onValueChange = { deleteOwnershipPw = it.take(AuthValidation.PASSWORD_MAX); onClearSecurityError() },
                    label = deletePwLabel,
                    visible = showDeleteOwnerPw,
                    onToggleVisible = { showDeleteOwnerPw = !showDeleteOwnerPw },
                    showLabel = stringResource(R.string.auth_show_password, deletePwLabel),
                    hideLabel = stringResource(R.string.auth_hide_password, deletePwLabel),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !securityBusy,
                    isError = securityError != null,
                    supportingText = securityError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                )
            } else {
                securityError?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun ChangeAccountPasswordDialog(
    username: String,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (ownershipPassword: String, newAccountPassword: String) -> Unit,
) {
    var ownershipPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    var showOwner by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    val ownershipPwLabel = stringResource(R.string.auth_ownership_password)
    val newPwLabel = stringResource(R.string.auth_new_account_password)
    val confirmPwLabel = stringResource(R.string.auth_confirm_new_account_password)

    val newPwErr = if (newPw.isNotEmpty()) {
        AuthValidation.validateAccountPassword(newPw, username)
            ?: if (ownershipPw.isNotEmpty() && AuthValidation.passwordsMatch(newPw, ownershipPw)) {
                "Account password must be different from your ownership password."
            } else null
    } else null
    val confirmErr = AuthValidation.validateConfirm(newPw, confirmPw, "New account passwords")
    val valid = ownershipPw.isNotEmpty() && newPw.isNotEmpty() && newPwErr == null && newPw == confirmPw

    SystemDialog(
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.settings_change_password),
        text = stringResource(R.string.settings_change_password_body),
        confirmLabel = stringResource(R.string.action_save),
        confirmEnabled = !busy && valid,
        onConfirm = { onSubmit(ownershipPw, newPw) },
        dismissLabel = stringResource(R.string.action_cancel),
    ) {
        RzPasswordField(
            value = ownershipPw,
            onValueChange = { ownershipPw = it.take(AuthValidation.PASSWORD_MAX) },
            label = ownershipPwLabel,
            visible = showOwner,
            onToggleVisible = { showOwner = !showOwner },
            showLabel = stringResource(R.string.auth_show_password, ownershipPwLabel),
            hideLabel = stringResource(R.string.auth_hide_password, ownershipPwLabel),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        RzPasswordField(
            value = newPw,
            onValueChange = { newPw = it.take(AuthValidation.PASSWORD_MAX) },
            label = newPwLabel,
            visible = showNew,
            onToggleVisible = { showNew = !showNew },
            showLabel = stringResource(R.string.auth_show_password, newPwLabel),
            hideLabel = stringResource(R.string.auth_hide_password, newPwLabel),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            isError = newPwErr != null,
            supportingText = newPwErr ?: stringResource(R.string.auth_account_password_help),
        )
        RzPasswordField(
            value = confirmPw,
            onValueChange = { confirmPw = it.take(AuthValidation.PASSWORD_MAX) },
            label = confirmPwLabel,
            visible = showConfirm,
            onToggleVisible = { showConfirm = !showConfirm },
            showLabel = stringResource(R.string.auth_show_password, confirmPwLabel),
            hideLabel = stringResource(R.string.auth_hide_password, confirmPwLabel),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            isError = confirmErr != null,
            supportingText = confirmErr,
        )
        error?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun ChangeOwnershipPasswordDialog(
    username: String,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (currentOwnershipPassword: String, accountPassword: String, newOwnershipPassword: String) -> Unit,
) {
    var currentOwnerPw by remember { mutableStateOf("") }
    var accountPw by remember { mutableStateOf("") }
    var newOwnerPw by remember { mutableStateOf("") }
    var confirmOwnerPw by remember { mutableStateOf("") }
    var showCurrentOwner by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showNewOwner by remember { mutableStateOf(false) }
    var showConfirmOwner by remember { mutableStateOf(false) }
    val currentOwnerPwLabel = stringResource(R.string.auth_current_ownership_password)
    val accountPwLabel = stringResource(R.string.auth_account_password)
    val newOwnerPwLabel = stringResource(R.string.auth_new_ownership_password)
    val confirmOwnerPwLabel = stringResource(R.string.auth_confirm_new_ownership_password)

    val newErr = if (newOwnerPw.isNotEmpty()) {
        AuthValidation.validateOwnershipPassword(newOwnerPw, accountPw, username)
            ?: if (newOwnerPw == currentOwnerPw) "New ownership password must differ from the current one." else null
    } else null
    val confirmErr = AuthValidation.validateConfirm(newOwnerPw, confirmOwnerPw, "New ownership passwords")
    val valid = currentOwnerPw.isNotEmpty() && accountPw.isNotEmpty() && newOwnerPw.isNotEmpty() && newErr == null && newOwnerPw == confirmOwnerPw

    SystemDialog(
        onDismiss = { if (!busy) onDismiss() },
        title = stringResource(R.string.settings_change_ownership_password),
        text = stringResource(R.string.settings_change_ownership_password_body),
        confirmLabel = stringResource(R.string.action_save),
        confirmEnabled = !busy && valid,
        onConfirm = { onSubmit(currentOwnerPw, accountPw, newOwnerPw) },
        dismissLabel = stringResource(R.string.action_cancel),
    ) {
        RzPasswordField(
            value = currentOwnerPw,
            onValueChange = { currentOwnerPw = it.take(AuthValidation.PASSWORD_MAX) },
            label = currentOwnerPwLabel,
            visible = showCurrentOwner,
            onToggleVisible = { showCurrentOwner = !showCurrentOwner },
            showLabel = stringResource(R.string.auth_show_password, currentOwnerPwLabel),
            hideLabel = stringResource(R.string.auth_hide_password, currentOwnerPwLabel),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        RzPasswordField(
            value = accountPw,
            onValueChange = { accountPw = it.take(AuthValidation.PASSWORD_MAX) },
            label = accountPwLabel,
            visible = showAccount,
            onToggleVisible = { showAccount = !showAccount },
            showLabel = stringResource(R.string.auth_show_password, accountPwLabel),
            hideLabel = stringResource(R.string.auth_hide_password, accountPwLabel),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        RzPasswordField(
            value = newOwnerPw,
            onValueChange = { newOwnerPw = it.take(AuthValidation.PASSWORD_MAX) },
            label = newOwnerPwLabel,
            visible = showNewOwner,
            onToggleVisible = { showNewOwner = !showNewOwner },
            showLabel = stringResource(R.string.auth_show_password, newOwnerPwLabel),
            hideLabel = stringResource(R.string.auth_hide_password, newOwnerPwLabel),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            isError = newErr != null,
            supportingText = newErr ?: stringResource(R.string.auth_ownership_password_help),
        )
        RzPasswordField(
            value = confirmOwnerPw,
            onValueChange = { confirmOwnerPw = it.take(AuthValidation.PASSWORD_MAX) },
            label = confirmOwnerPwLabel,
            visible = showConfirmOwner,
            onToggleVisible = { showConfirmOwner = !showConfirmOwner },
            showLabel = stringResource(R.string.auth_show_password, confirmOwnerPwLabel),
            hideLabel = stringResource(R.string.auth_hide_password, confirmOwnerPwLabel),
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            isError = confirmErr != null,
            supportingText = confirmErr,
        )
        error?.let { Text(it, color = RzColors.Danger, style = MaterialTheme.typography.bodySmall) }
    }
}

/** Rows sit closer to the window's edge than prose does, like a settings list. */
private val RowsPadding = 16.dp

/** A window of setting rows, packed tight (the window itself spaces its children 12dp apart). */
@Composable
private fun SettingsWindow(label: String, content: @Composable ColumnScope.() -> Unit) =
    SystemWindow(label = label, emphasis = false, contentPadding = RowsPadding) { Column(content = content) }

/**
 * One compact setting: its name, an optional "i" that unfolds a description below the row
 * (hidden until asked for, so the screen stays clean), and its control at the end. With
 * [onClick] the whole row is a button (Download my data, Sign out, ...).
 */
@Composable
private fun SettingRow(
    title: String,
    info: String? = null,
    openInfo: String? = null,
    titleColor: Color = RzColors.TextPrimary,
    onClick: (() -> Unit)? = null,
    // The control says the title itself (a switch named after it), so a screen reader skips the text.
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

/** The small "i" beside a setting's name: cyan while its description is showing. */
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
