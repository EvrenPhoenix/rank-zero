package app.rankzero.android.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors

/** Instant discoverable (usernameless) passkey sign-in screen. */
@Composable
internal fun SignInPasskeyContent(
    ui: AuthUiState,
    onBack: () -> Unit,
    onSignInWithPasskey: () -> Unit,
    onGoRecover: () -> Unit,
    onGoCreateAccount: () -> Unit,
    onOpenLegal: (LegalDoc) -> Unit,
) {
    AuthScaffold(onBack = onBack) {
        ScreenHeading(
            text = stringResource(R.string.auth_signin_title),
            subtitle = stringResource(R.string.auth_signin_subtitle),
        )

        SystemWindow(label = stringResource(R.string.auth_signin_window_label)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RzIconView(RzIcon.SHIELD, RzColors.Cyan, size = 28.dp)
                Text(
                    stringResource(R.string.auth_signin_explain),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RzColors.TextPrimary,
                )
            }

            FeedbackBanner(notice = ui.notice, error = ui.error)

            GlowButton(
                text = ui.busyLabel ?: stringResource(R.string.auth_action_signin_passkey),
                onClick = onSignInWithPasskey,
                loading = ui.busy,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                RzIconView(RzIcon.DEVICE, RzColors.TextMuted, size = 18.dp)
                Text(
                    stringResource(R.string.auth_signin_other_device_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.TextMuted,
                )
            }
        }

        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LineButton(
                text = stringResource(R.string.auth_action_recover_account),
                onClick = onGoRecover,
                enabled = !ui.busy,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = onGoCreateAccount, enabled = !ui.busy) {
                Text(stringResource(R.string.auth_new_here_create), color = RzColors.Cyan)
            }
            Spacer(Modifier.height(4.dp))
            LegalLinksRow(onOpen = onOpenLegal)
        }
    }
}
