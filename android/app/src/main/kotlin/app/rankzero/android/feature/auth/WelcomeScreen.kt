package app.rankzero.android.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.android.R
import app.rankzero.android.ui.term
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Flagship welcome screen: establishes Rank Zero's identity and trust immediately.
 * One username, one passkey, one 32-character recovery key.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WelcomeContent(
    onCreateAccount: () -> Unit,
    onSignIn: () -> Unit,
    onRecoverAccount: () -> Unit,
    onOpenLegal: (LegalDoc) -> Unit,
) {
    AuthScaffold {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            AppMark(size = 96.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    term("app_name").uppercase(),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = 6.sp),
                    color = RzColors.TextPrimary,
                )
                Text(
                    stringResource(R.string.welcome_headline),
                    style = MaterialTheme.typography.titleMedium,
                    color = RzColors.Cyan,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.welcome_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = RzColors.TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                TrustChip(RzIcon.KEY, stringResource(R.string.welcome_chip_passkey))
                TrustChip(RzIcon.SHIELD, stringResource(R.string.welcome_chip_no_passwords))
                TrustChip(RzIcon.LOCK, stringResource(R.string.welcome_chip_private))
            }

            Spacer(Modifier.height(12.dp))

            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlowButton(
                    text = stringResource(R.string.auth_action_create_account),
                    onClick = onCreateAccount,
                    modifier = Modifier.fillMaxWidth(),
                )
                LineButton(
                    text = stringResource(R.string.auth_action_signin),
                    onClick = onSignIn,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = onRecoverAccount) {
                    Text(
                        stringResource(R.string.auth_action_recover_discreet),
                        color = RzColors.TextMuted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            LegalLinksRow(onOpen = onOpenLegal)
        }
    }
}
