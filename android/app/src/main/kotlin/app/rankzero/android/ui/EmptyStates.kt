package app.rankzero.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.SystemStatus
import app.rankzero.core.designsystem.component.SystemText
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Shown when a screen has nothing saved on the phone yet and the server can't be reached
 * (first launch offline, or a flaky connection). Says what happened and offers one clear way out.
 */
@Composable
fun NoSignal(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    SystemWindow(modifier.fillMaxWidth(), label = term("system")) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SystemStatus(stringResource(R.string.empty_offline_title), RzColors.Warning, pulsing = false)
            SystemText(systemLine("no_signal"), style = MaterialTheme.typography.bodyLarge, color = RzColors.TextPrimary)
            GlowButton(stringResource(R.string.action_retry), onClick = onRetry, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** A quiet "loading" line while the first answer is on its way. */
@Composable
fun Loading(modifier: Modifier = Modifier) {
    SystemStatus(stringResource(R.string.syncing), RzColors.Cyan, pulsing = true, modifier = modifier)
}
