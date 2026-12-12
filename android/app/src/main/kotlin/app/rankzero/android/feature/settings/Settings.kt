package app.rankzero.android.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.android.ui.ScreenHeader
import app.rankzero.core.data.network.MeDto
import app.rankzero.core.data.network.SettingsRequest
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzSwitch
import app.rankzero.core.designsystem.component.Stepper
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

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
        _reminderDraft.value = ReminderDraft(hour)
        reminderSave?.cancel()
        reminderSave = viewModelScope.launch {
            delay(REMINDER_SETTLE_MS)
            val s = player.cachedMe()?.settings
            if (s != null) {
                val time = hour?.let { "%02d:00".format(it) }
                val r = player.saveSettings(SettingsRequest(s.goals, s.limitations, s.limitationsNote, s.trainingDays, time, s.timezone))
                if (r.isSuccess) reminders.schedule(time) else _message.value = r.exceptionOrNull()?.userMessage()
            }
            _reminderDraft.value = null
        }
    }

    fun export(context: Context) = viewModelScope.launch {
        player.exportData()
            .onSuccess { json ->
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                val file = File(dir, "rank-zero-export.json").apply { writeText(json) }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
            }
            .onFailure { _message.value = it.userMessage() }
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
        _aiDraft.value = on
        viewModelScope.launch {
            player.setAiTuning(on).onFailure { _message.value = it.userMessage() }
            _aiDraft.value = null
        }
    }

    /** Like [setAiTuning], for Personalisation (only while System tuning is on). */
    fun setAiPersonal(on: Boolean) {
        if (_aiDraft.value != null || _personalDraft.value != null) return
        _personalDraft.value = on
        viewModelScope.launch {
            player.setAiPersonal(on).onFailure { _message.value = it.userMessage() }
            _personalDraft.value = null
        }
    }

    fun delete() = viewModelScope.launch { player.deleteAccount().onFailure { _message.value = it.userMessage() } }
    fun signOut() = viewModelScope.launch { reminders.schedule(null); player.signOut() }
}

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
    val context = LocalContext.current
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
            context.startActivity(
                Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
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
        onDelete = { vm.delete() },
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
    onDelete: () -> Unit,
    reminderDraft: ReminderDraft? = null,
    notificationsBlocked: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
    aiDraft: Boolean? = null,
    onSetAiPersonal: (Boolean) -> Unit = {},
    personalDraft: Boolean? = null,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val saved = me?.settings?.reminderTime?.substringBefore(":")?.toIntOrNull()
    val reminder = if (reminderDraft != null) reminderDraft.hour else saved
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ScreenHeader(stringResource(R.string.tab_settings))
        SystemWindow(label = stringResource(R.string.settings_reminders), emphasis = false) {
            Text(stringResource(R.string.settings_reminder_hint), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            if (reminder != null) {
                Stepper(reminder, { onSetReminder(it) }, min = 5, max = 22, suffix = ":00")
                if (notificationsBlocked) {
                    Text(stringResource(R.string.settings_notifications_off), style = MaterialTheme.typography.bodyMedium, color = RzColors.Warning)
                    LineButton(stringResource(R.string.settings_notifications_allow), onOpenNotificationSettings, Modifier.fillMaxWidth())
                }
                TextButton(onClick = { onSetReminder(null) }) { Text(stringResource(R.string.settings_reminder_off)) }
            } else TextButton(onClick = { onSetReminder(18) }) { Text(stringResource(R.string.settings_reminder_on)) }
        }
        // Opt-in AI. Shown only where AI is live, or while it is still on so it can always be switched off.
        if (me?.aiAvailable == true || me?.settings?.aiTuning == true) {
            val on = aiDraft ?: (me?.settings?.aiTuning == true)
            // Personalisation needs System tuning; switching tuning off switches it off too (the server does the same).
            val personal = personalDraft ?: (on && me?.settings?.aiPersonal == true)
            val aiTitle = stringResource(R.string.settings_ai_title)
            val personalTitle = stringResource(R.string.settings_ai_personal_title)
            SystemWindow(label = stringResource(R.string.settings_ai_title), emphasis = false) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.settings_ai_body), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted, modifier = Modifier.weight(1f))
                    RzSwitch(on, { onSetAiTuning(it) }, modifier = Modifier.semantics { contentDescription = aiTitle })
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(RzColors.Hairline))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(personalTitle, style = MaterialTheme.typography.titleSmall, color = if (on) RzColors.TextPrimary else RzColors.TextFaint)
                        Text(
                            stringResource(if (on) R.string.settings_ai_personal_body else R.string.settings_ai_personal_needs),
                            style = MaterialTheme.typography.bodyMedium,
                            color = RzColors.TextMuted,
                        )
                    }
                    RzSwitch(personal, { onSetAiPersonal(it) }, modifier = Modifier.semantics { contentDescription = personalTitle }, enabled = on && aiDraft == null)
                }
                if (aiDraft != null || personalDraft != null) Text(stringResource(R.string.settings_saving), style = MaterialTheme.typography.labelSmall, color = RzColors.Cyan)
            }
        }
        SystemWindow(label = stringResource(R.string.settings_data), emphasis = false) {
            var more by rememberSaveable { mutableStateOf(false) }
            Text(stringResource(R.string.settings_privacy), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            AnimatedVisibility(more) {
                Text(
                    stringResource(R.string.settings_privacy_more) + if (me?.aiAvailable == true) " " + stringResource(R.string.settings_privacy_ai) else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = RzColors.TextMuted,
                )
            }
            TextButton(onClick = { more = !more }) { Text(stringResource(if (more) R.string.settings_less else R.string.settings_more)) }
            LineButton(stringResource(R.string.settings_export), onClick = onExport, modifier = Modifier.fillMaxWidth())
        }
        SystemWindow(label = stringResource(R.string.settings_account), emphasis = false) {
            LineButton(stringResource(R.string.settings_signout), onClick = onSignOut, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.settings_delete), color = RzColors.Danger) }
        }
        message?.let { Text(it, color = RzColors.Warning) }
        Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.settings_delete_confirm)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.settings_delete), color = RzColors.Danger) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
