package app.rankzero.android.feature.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.notifications.ReminderScheduler
import app.rankzero.core.data.network.SettingsRequest
import app.rankzero.core.data.repository.AvatarDef
import app.rankzero.core.data.repository.GameData
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.AvatarSigil
import app.rankzero.core.designsystem.component.AvatarSpec
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.RzSwitch
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.StepProgress
import app.rankzero.core.designsystem.component.Stepper
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnbStep { PROFILE, GOALS, LIMITS, SCHEDULE, SAFETY }

data class OnbUi(
    val step: OnbStep = OnbStep.PROFILE,
    val username: String = "",
    val usernameLocked: Boolean = false,
    val birthYear: String = "",
    val avatarId: String = "a01",
    val goals: Set<String> = setOf("habit"),
    val limitations: Set<String> = emptySet(),
    val note: String = "",
    val consent: Boolean = false,
    val days: Set<Int> = setOf(1, 3, 5),
    val reminderOn: Boolean = true,
    val reminderHour: Int = 18,
    val busy: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val player: PlayerRepository,
    private val reminders: ReminderScheduler,
    val gameData: GameData,
) : ViewModel() {
    private val _ui = MutableStateFlow(OnbUi())
    val ui = _ui.asStateFlow()

    init {
        viewModelScope.launch {
            val me = player.cachedMe()
            when {
                me?.profile != null -> _ui.update {
                    it.copy(
                        step = OnbStep.GOALS,
                        username = me.profile!!.username,
                        usernameLocked = me.authMethod == "password",
                        avatarId = me.profile!!.avatarId,
                    )
                }
                me?.accountUsername != null -> _ui.update {
                    it.copy(username = me.accountUsername!!, usernameLocked = true)
                }
            }
        }
    }

    fun edit(f: (OnbUi) -> OnbUi) = _ui.update { f(it).copy(error = null) }
    fun back() {
        if (_ui.value.busy) return
        _ui.update { it.copy(step = OnbStep.entries[(it.step.ordinal - 1).coerceAtLeast(0)], error = null) }
    }

    fun next() {
        val s = _ui.value
        if (s.busy) return
        when (s.step) {
            OnbStep.PROFILE -> {
                if (!s.usernameLocked) {
                    app.rankzero.android.feature.auth.AuthValidation.validateUsername(s.username)?.let { msg ->
                        _ui.update { it.copy(error = msg) }
                        return
                    }
                }
                val year = s.birthYear.toIntOrNull()
                if (year == null || year !in 1900..java.time.Year.now().value) {
                    _ui.update { it.copy(error = "Enter your birth year") }
                    return
                }
                _ui.update { it.copy(busy = true, error = null) }
                viewModelScope.launch {
                    val r = player.saveProfile(s.username, s.avatarId, year)
                    _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage(), step = if (r.isSuccess) OnbStep.GOALS else it.step) }
                }
            }
            OnbStep.GOALS -> _ui.update { it.copy(step = OnbStep.LIMITS) }
            OnbStep.LIMITS -> if (!s.consent) _ui.update { it.copy(error = "Please tick the consent box to continue") } else _ui.update { it.copy(step = OnbStep.SCHEDULE) }
            OnbStep.SCHEDULE -> if (s.days.size !in 2..6) _ui.update { it.copy(error = "Pick 2 to 6 days") } else _ui.update { it.copy(step = OnbStep.SAFETY) }
            OnbStep.SAFETY -> {
                _ui.update { it.copy(busy = true, error = null) }
                viewModelScope.launch {
                    val reminder = if (s.reminderOn) "%02d:00".format(Locale.ROOT, s.reminderHour) else null // Latin digits in every locale
                    val r = player.saveSettings(
                        SettingsRequest(
                            goals = s.goals.toList(),
                            limitations = s.limitations.toList(),
                            limitationsNote = s.note.takeIf { it.isNotBlank() },
                            trainingDays = s.days.sorted(),
                            reminderTime = reminder,
                            timezone = ZoneId.systemDefault().id,
                        ),
                    )
                    if (r.isSuccess) reminders.schedule(reminder)
                    _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage()) }
                }
            }
        }
    }

    fun restDaysFor(days: Set<Int>): List<Int> = gameData.engine.restDays(days.sorted())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(vm: OnboardingViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    OnboardingContent(ui, vm.gameData.avatars, vm::restDaysFor, onEdit = { vm.edit(it) }, onBack = vm::back, onNext = vm::next)
}

/** Onboarding drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun OnboardingContent(
    ui: OnbUi,
    avatars: List<AvatarDef>,
    restDaysFor: (Set<Int>) -> List<Int>,
    onEdit: ((OnbUi) -> OnbUi) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Where you are in setup: a short segmented bar, one step per segment.
        StepProgress(stringResource(R.string.onb_step, ui.step.ordinal + 1, OnbStep.entries.size), ui.step.ordinal + 1, OnbStep.entries.size)
        when (ui.step) {
            OnbStep.PROFILE -> SystemWindow(label = stringResource(R.string.onb_profile_title)) {
                RzTextField(
                    ui.username,
                    { v -> if (!ui.usernameLocked) onEdit { it.copy(username = v.take(20)) } },
                    stringResource(R.string.onb_username),
                    Modifier.fillMaxWidth(),
                    enabled = !ui.usernameLocked,
                    supportingText = stringResource(if (ui.usernameLocked) R.string.onb_username_locked else R.string.onb_username_help),
                )
                RzTextField(ui.birthYear, { v -> onEdit { it.copy(birthYear = v.filter(Char::isDigit).take(4)) } }, stringResource(R.string.onb_birth_year), Modifier.fillMaxWidth(), numeric = true, supportingText = stringResource(R.string.onb_age_note))
                Text(stringResource(R.string.onb_avatar), style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
                // Even rows of six (of four on narrow phones), so the grid never ends ragged.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = if (maxWidth >= 312.dp) 6 else 4
                    // One choice among twelve: a screen reader hears radio buttons ("Spark in a diamond, selected").
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        avatars.chunked(cols).forEach { row ->
                            Row(Modifier.fillMaxWidth()) {
                                row.forEach { a ->
                                    val picked = a.id == ui.avatarId
                                    // The ids are plain English words ("spark", "diamond"): enough to tell them apart by ear.
                                    val name = stringResource(R.string.a11y_avatar, a.glyph.replaceFirstChar { it.uppercase() }, a.shape)
                                    // A thin ring marks the pick; same 52dp footprint either way, so the grid never reflows.
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                        AvatarSigil(
                                            AvatarSpec(a.id, a.shape, a.palette, a.glyph),
                                            Modifier
                                                .clip(CircleShape)
                                                .border(1.5.dp, if (picked) RzColors.Cyan else Color.Transparent, CircleShape)
                                                .selectable(picked, role = Role.RadioButton) { onEdit { it.copy(avatarId = a.id) } }
                                                .padding(4.dp),
                                            size = 44.dp,
                                            selected = picked,
                                            contentDescription = name,
                                        )
                                    }
                                }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            OnbStep.GOALS -> SystemWindow(label = stringResource(R.string.onb_goals_title)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("strength" to R.string.goal_strength, "energy" to R.string.goal_energy, "habit" to R.string.goal_habit, "mobility" to R.string.goal_mobility, "confidence" to R.string.goal_confidence, "stress" to R.string.goal_stress).forEach { (k, label) ->
                        RzChip(stringResource(label), k in ui.goals, { onEdit { it.copy(goals = it.goals.toggle(k)) } })
                    }
                }
            }
            OnbStep.LIMITS -> SystemWindow(label = stringResource(R.string.onb_limits_title)) {
                Text(stringResource(R.string.onb_limits_help), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("wrists" to R.string.lim_wrists, "shoulders" to R.string.lim_shoulders, "lower_back" to R.string.lim_lower_back, "knees" to R.string.lim_knees, "ankles" to R.string.lim_ankles, "neck" to R.string.lim_neck).forEach { (k, label) ->
                        RzChip(stringResource(label), k in ui.limitations, { onEdit { it.copy(limitations = it.limitations.toggle(k)) } })
                    }
                }
                RzTextField(ui.note, { v -> onEdit { it.copy(note = v.take(200)) } }, stringResource(R.string.onb_limits_note), Modifier.fillMaxWidth(), singleLine = false)
                // The whole line toggles, and the box sits on the window's edge (not inset by its own touch padding).
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(ui.consent, role = Role.Checkbox) { c -> onEdit { it.copy(consent = c) } },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                        Checkbox(ui.consent, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = RzColors.Cyan, uncheckedColor = RzColors.TextMuted))
                    }
                    Text(stringResource(R.string.onb_consent), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextPrimary)
                }
            }
            OnbStep.SCHEDULE -> SystemWindow(label = stringResource(R.string.onb_schedule_title)) {
                Text(stringResource(R.string.onb_schedule_help), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
                val locale = LocalConfiguration.current.locales[0]
                // The whole week on one line, equal widths.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { d ->
                        RzChip(DayOfWeek.of(d).getDisplayName(TextStyle.SHORT, locale), d in ui.days, { onEdit { it.copy(days = it.days.toggle(d)) } }, Modifier.weight(1f), compact = true)
                    }
                }
                if (ui.days.size in 2..6) {
                    val rest = restDaysFor(ui.days).joinToString { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale) }
                    Text(stringResource(R.string.onb_rest_days, rest), style = MaterialTheme.typography.bodyMedium, color = RzColors.Cyan)
                }
                // The reminder as setting rows, the same as in Settings later on.
                Column {
                    Hairline()
                    val reminderTitle = stringResource(R.string.onb_reminder)
                    OnbRow(reminderTitle, namedControl = true) {
                        RzSwitch(ui.reminderOn, { on ->
                            onEdit { it.copy(reminderOn = on) }
                            if (on && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }, Modifier.semantics { contentDescription = reminderTitle })
                    }
                    if (ui.reminderOn) {
                        Hairline()
                        OnbRow(stringResource(R.string.settings_reminder_time)) {
                            Stepper(ui.reminderHour, { h -> onEdit { it.copy(reminderHour = h) } }, stringResource(R.string.a11y_hour_earlier), stringResource(R.string.a11y_hour_later), min = 5, max = 22, text = "${ui.reminderHour}:00", compact = true)
                        }
                    }
                }
            }
            OnbStep.SAFETY -> SystemWindow(label = stringResource(R.string.onb_safety_title)) {
                Text(stringResource(R.string.onb_safety_body), style = MaterialTheme.typography.bodyLarge, color = RzColors.TextPrimary)
                Text(app.rankzero.android.ui.systemLine("safety_stop"), style = MaterialTheme.typography.bodyMedium, color = RzColors.Warning)
            }
        }
        ui.error?.let { Text(it, color = RzColors.Warning) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ui.step != OnbStep.PROFILE) LineButton(stringResource(R.string.action_back), onClick = onBack, enabled = !ui.busy)
            GlowButton(
                stringResource(if (ui.step == OnbStep.SAFETY) R.string.onb_safety_ack else R.string.action_continue),
                modifier = Modifier.weight(1f),
                onClick = onNext,
                enabled = ui.step != OnbStep.PROFILE || ui.username.length >= 3,
                loading = ui.busy,
            )
        }
    }
}

/** One setting line: its name, then its control at the end. */
@Composable
private fun OnbRow(title: String, namedControl: Boolean = false, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        // With a switch named after the row, a screen reader hears the name once, on the switch.
        Text(
            title,
            Modifier.weight(1f).then(if (namedControl) Modifier.clearAndSetSemantics {} else Modifier),
            style = MaterialTheme.typography.titleSmall,
            color = RzColors.TextPrimary,
        )
        control()
    }
}

@Composable
private fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(RzColors.Line))

private fun <T> Set<T>.toggle(v: T) = if (v in this) this - v else this + v
