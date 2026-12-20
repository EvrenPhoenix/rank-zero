package app.rankzero.android.feature.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.BackHeader
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.core.data.network.QuestCheckinDto
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemText
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class CheckinViewModel @Inject constructor(
    private val quests: QuestRepository,
    private val player: PlayerRepository,
) : ViewModel() {
    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    /** Today's saved answers (null inside = none yet); null until Room has answered. */
    private val _prefill = MutableStateFlow<Prefill?>(null)
    val prefill: StateFlow<Prefill?> = _prefill.asStateFlow()
    private var boundDate: String? = null

    data class Prefill(val answers: QuestCheckinDto?)

    fun bind(date: String) {
        if (boundDate == date) return
        boundDate = date
        viewModelScope.launch { _prefill.value = Prefill(quests.quest(date)?.checkin) }
    }

    /**
     * Offline-first: the check-in goes into Room + the outbox and the screen closes at once.
     * SyncWorker sends it in the background. Never wait for the network here: a slow server
     * made the button look dead.
     */
    fun save(date: String, energy: Int, soreness: Int, sleep: Int, pain: Boolean, area: String, then: () -> Unit) {
        if (_saving.value) return // ignore double taps
        _saving.value = true
        viewModelScope.launch {
            try {
                quests.checkin(date, energy, soreness, sleep, pain, area.takeIf { it.isNotBlank() }, player.cachedMe())
                then()
            } finally {
                _saving.value = false
            }
        }
    }
}

@Composable
fun CheckinScreen(date: String, onDone: () -> Unit, onBack: () -> Unit, vm: CheckinViewModel = hiltViewModel()) {
    LaunchedEffect(date) { vm.bind(date) }
    val saving by vm.saving.collectAsStateWithLifecycle()
    val prefill by vm.prefill.collectAsStateWithLifecycle()
    // A Room read is quick: wait for it rather than show defaults that then jump.
    val p = prefill ?: return
    CheckinContent(saving, initial = p.answers, onBack = onBack) { energy, soreness, sleep, pain, area -> vm.save(date, energy, soreness, sleep, pain, area, onDone) }
}

/** The check-in drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun CheckinContent(
    saving: Boolean,
    initial: QuestCheckinDto? = null,
    onBack: () -> Unit = {},
    onSave: (energy: Int, soreness: Int, sleep: Int, pain: Boolean, area: String) -> Unit,
) {
    // An update starts from what was saved; a first check-in from the middle of each scale.
    var energy by rememberSaveable { mutableIntStateOf(initial?.energy ?: 3) }
    var soreness by rememberSaveable { mutableIntStateOf(initial?.soreness ?: 2) }
    var sleep by rememberSaveable { mutableIntStateOf(initial?.sleep ?: 3) }
    var pain by rememberSaveable { mutableStateOf(initial?.pain ?: false) }
    var area by rememberSaveable { mutableStateOf(initial?.painArea.orEmpty()) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackHeader(stringResource(R.string.today_checkin), onBack = onBack)
        SystemWindow(label = term("system")) {
            SystemText(systemLine("checkin_prompt"), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
            Scale(stringResource(R.string.checkin_energy), stringArrayResource(R.array.checkin_energy_words), energy) { energy = it }
            Scale(stringResource(R.string.checkin_soreness), stringArrayResource(R.array.checkin_soreness_words), soreness) { soreness = it }
            Scale(stringResource(R.string.checkin_sleep), stringArrayResource(R.array.checkin_sleep_words), sleep) { sleep = it }
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QuestionLabel(stringResource(R.string.checkin_pain), stringResource(if (pain) R.string.checkin_yes else R.string.checkin_no))
                // Two equal halves across the window, like the 1-5 scales above.
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RzChip(stringResource(R.string.checkin_no), !pain, { pain = false }, Modifier.weight(1f), role = Role.RadioButton)
                    RzChip(stringResource(R.string.checkin_yes), pain, { pain = true }, Modifier.weight(1f), role = Role.RadioButton)
                }
                if (pain) {
                    RzTextField(area, { area = it.take(80) }, stringResource(R.string.checkin_pain_where), Modifier.fillMaxWidth())
                    Text(systemLine("quest_pain"), style = MaterialTheme.typography.bodyMedium, color = RzColors.Warning)
                }
            }
        }
        GlowButton(
            stringResource(R.string.checkin_save),
            onClick = { onSave(energy, soreness, sleep, pain, area) },
            modifier = Modifier.fillMaxWidth(),
            loading = saving,
        )
    }
}

@Composable
private fun Scale(label: String, words: Array<String>, value: Int, onChange: (Int) -> Unit) {
    val safeValue = value.coerceIn(1, words.size.coerceAtLeast(1))
    // One group per question, a little apart from the next, so the window reads as three questions.
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // "Energy · Good": the word for the chosen value, so 1-5 never has to be decoded.
        QuestionLabel(label, words.getOrElse(safeValue - 1) { "" })
        // Five equal targets across the window, with the two ends named so the direction is clear.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { v ->
                    // Named, not described as a state: a state description would replace "selected".
                    RzChip("$v", v == safeValue, { onChange(v) }, Modifier.weight(1f).semantics { contentDescription = "$v, ${words.getOrElse(v - 1) { "" }}" }, role = Role.RadioButton)
                }
            }
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                Text(words.first(), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint, modifier = Modifier.weight(1f))
                Text(words.last(), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
            }
        }
    }
}

/** "Energy · Okay": the question in grey, the current answer in cyan. */
@Composable
private fun QuestionLabel(question: String, answer: String) {
    // One stop for a screen reader, without the dot: "Energy, Okay".
    Row(Modifier.clearAndSetSemantics { text = AnnotatedString("$question, $answer") }, verticalAlignment = Alignment.CenterVertically) {
        Text(question, style = MaterialTheme.typography.labelLarge, color = RzColors.TextMuted)
        Text(" · $answer", style = MaterialTheme.typography.labelLarge, color = RzColors.Cyan)
    }
}
