package app.rankzero.android.feature.checkin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.BackHeader
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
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
class CheckinViewModel @Inject constructor(private val quests: QuestRepository) : ViewModel() {
    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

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
                quests.checkin(date, energy, soreness, sleep, pain, area.takeIf { it.isNotBlank() })
                then()
            } finally {
                _saving.value = false
            }
        }
    }
}

@Composable
fun CheckinScreen(date: String, onDone: () -> Unit, onBack: () -> Unit, vm: CheckinViewModel = hiltViewModel()) {
    val saving by vm.saving.collectAsStateWithLifecycle()
    CheckinContent(saving, onBack = onBack) { energy, soreness, sleep, pain, area -> vm.save(date, energy, soreness, sleep, pain, area, onDone) }
}

/** The check-in drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun CheckinContent(
    saving: Boolean,
    initialPain: Boolean = false,
    onBack: () -> Unit = {},
    onSave: (energy: Int, soreness: Int, sleep: Int, pain: Boolean, area: String) -> Unit,
) {
    var energy by remember { mutableIntStateOf(3) }
    var soreness by remember { mutableIntStateOf(2) }
    var sleep by remember { mutableIntStateOf(3) }
    var pain by remember { mutableStateOf(initialPain) }
    var area by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackHeader(stringResource(R.string.today_checkin), onBack = onBack)
        SystemWindow(label = term("system")) {
            SystemText(systemLine("checkin_prompt"), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
            Scale(stringResource(R.string.checkin_energy), stringArrayResource(R.array.checkin_energy_words), energy) { energy = it }
            Scale(stringResource(R.string.checkin_soreness), stringArrayResource(R.array.checkin_soreness_words), soreness) { soreness = it }
            Scale(stringResource(R.string.checkin_sleep), stringArrayResource(R.array.checkin_sleep_words), sleep) { sleep = it }
            Text(stringResource(R.string.checkin_pain), style = MaterialTheme.typography.labelLarge, color = RzColors.TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RzChip(stringResource(R.string.checkin_no), !pain, { pain = false })
                RzChip(stringResource(R.string.checkin_yes), pain, { pain = true })
            }
            if (pain) {
                RzTextField(area, { area = it.take(80) }, stringResource(R.string.checkin_pain_where), Modifier.fillMaxWidth())
                Text(systemLine("quest_pain"), style = MaterialTheme.typography.bodyMedium, color = RzColors.Warning)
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
    // "Energy · Good": the word for the chosen value, so 1-5 never has to be decoded.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
        Text(" · " + words[value - 1], style = MaterialTheme.typography.labelMedium, color = RzColors.Cyan)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..5).forEach { v ->
            RzChip("$v", v == value, { onChange(v) }, Modifier.semantics { stateDescription = words[v - 1] })
        }
    }
}
