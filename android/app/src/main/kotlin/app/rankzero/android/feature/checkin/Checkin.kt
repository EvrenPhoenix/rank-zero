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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.rankzero.android.R
import app.rankzero.android.ui.systemLine
import app.rankzero.core.data.repository.QuestRepository
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.RzChip
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CheckinViewModel @Inject constructor(private val quests: QuestRepository) : ViewModel() {
    fun save(date: String, energy: Int, soreness: Int, sleep: Int, pain: Boolean, area: String, then: () -> Unit) = viewModelScope.launch {
        quests.checkin(date, energy, soreness, sleep, pain, area.takeIf { it.isNotBlank() })
        quests.sync()
        then()
    }
}

@Composable
fun CheckinScreen(date: String, onDone: () -> Unit, vm: CheckinViewModel = hiltViewModel()) {
    var energy by remember { mutableIntStateOf(3) }
    var soreness by remember { mutableIntStateOf(2) }
    var sleep by remember { mutableIntStateOf(3) }
    var pain by remember { mutableStateOf(false) }
    var area by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SystemWindow(label = stringResource(R.string.today_checkin)) {
            Text(systemLine("checkin_prompt"), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
            Scale(stringResource(R.string.checkin_energy), energy) { energy = it }
            Scale(stringResource(R.string.checkin_soreness), soreness) { soreness = it }
            Scale(stringResource(R.string.checkin_sleep), sleep) { sleep = it }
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
        GlowButton(stringResource(R.string.checkin_save), onClick = { vm.save(date, energy, soreness, sleep, pain, area, onDone) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Scale(label: String, value: Int, onChange: (Int) -> Unit) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = RzColors.TextMuted)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { (1..5).forEach { v -> RzChip("$v", v == value, { onChange(v) }) } }
}
