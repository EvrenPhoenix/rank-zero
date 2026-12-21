package app.rankzero.android.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors

/** Effortless username-only account creation backed by native Android passkeys. */
@Composable
internal fun CreateAccountContent(
    ui: AuthUiState,
    onBack: () -> Unit,
    onUsernameChange: (String) -> Unit,
    onRetryAvailability: () -> Unit,
    onCreateAccount: () -> Unit,
    onGoSignIn: () -> Unit,
    onOpenLegal: (LegalDoc) -> Unit,
) {
    val canCreate = ui.usernameStatus is UsernameStatus.Available && !ui.busy
    val isFieldError = ui.usernameStatus is UsernameStatus.Taken || ui.usernameStatus is UsernameStatus.Invalid

    AuthScaffold(onBack = onBack) {
        ScreenHeading(
            text = stringResource(R.string.auth_create_title),
            subtitle = stringResource(R.string.auth_create_subtitle),
        )

        SystemWindow(label = stringResource(R.string.auth_create_window_label)) {
            RzTextField(
                value = ui.username,
                onValueChange = onUsernameChange,
                label = stringResource(R.string.auth_username),
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy,
                isError = isFieldError,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (canCreate) onCreateAccount() }),
            )
            UsernameStatusRow(status = ui.usernameStatus, onRetry = onRetryAvailability)

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                RzIconView(RzIcon.KEY, RzColors.Cyan, size = 18.dp)
                Text(
                    stringResource(R.string.auth_create_passkey_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.TextMuted,
                )
            }

            FeedbackBanner(notice = ui.notice, error = ui.error)

            GlowButton(
                text = ui.busyLabel ?: stringResource(R.string.auth_action_create_account),
                onClick = onCreateAccount,
                loading = ui.busy,
                enabled = canCreate,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            TextButton(onClick = onGoSignIn, enabled = !ui.busy) {
                Text(stringResource(R.string.auth_already_have_account), color = RzColors.Cyan)
            }
            Spacer(Modifier.height(4.dp))
            LegalLinksRow(onOpen = onOpenLegal)
        }
    }
}
