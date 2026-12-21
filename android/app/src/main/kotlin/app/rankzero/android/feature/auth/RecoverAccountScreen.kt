package app.rankzero.android.feature.auth

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors

/**
 * FLAG_SECURE Account Recovery screen: username + 32-character recovery key (paste, file import,
 * or offline QR image decode), followed by creating a brand-new passkey.
 */
@Composable
internal fun RecoverAccountContent(
    ui: AuthUiState,
    onBack: () -> Unit,
    onUsernameChange: (String) -> Unit,
    onRecoveryKeyChange: (String) -> Unit,
    onImportedContent: (String) -> Unit,
    onImportError: () -> Unit,
    onSubmitRecover: () -> Unit,
) {
    SecureScreenEffect()
    val context = LocalContext.current
    val keyNormalised = RecoveryKeyUtils.normalise(ui.recoveryKeyInput)
    val keyValid = RecoveryKeyUtils.isValid(keyNormalised)
    val canSubmit = ui.username.isNotBlank() && keyValid && !ui.busy

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("Empty file")
        }.onSuccess(onImportedContent).onFailure { onImportError() }
    }

    val importQr = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: error("Unreadable image")
        }.onSuccess { bmp ->
            val decoded = RecoveryKeyUtils.decodeQrBitmap(bmp)
            if (decoded != null) onImportedContent(decoded) else onImportError()
        }.onFailure { onImportError() }
    }

    AuthScaffold(onBack = onBack) {
        ScreenHeading(
            text = stringResource(R.string.auth_recover_title),
            subtitle = stringResource(R.string.auth_recover_subtitle),
        )

        SystemWindow(label = stringResource(R.string.auth_recover_window_label)) {
            RzTextField(
                value = ui.username,
                onValueChange = onUsernameChange,
                label = stringResource(R.string.auth_username),
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next,
                ),
            )

            RzTextField(
                value = ui.recoveryKeyInput,
                onValueChange = onRecoveryKeyChange,
                label = stringResource(R.string.auth_recovery_key_field),
                modifier = Modifier.fillMaxWidth(),
                enabled = !ui.busy,
                singleLine = false,
                isError = keyNormalised.isNotEmpty() && !keyValid && keyNormalised.length >= 32,
                supportingText = when {
                    keyValid -> null
                    keyNormalised.isNotEmpty() -> stringResource(R.string.auth_recovery_key_count, keyNormalised.length)
                    else -> stringResource(R.string.auth_recovery_key_help)
                },
                supportingTextColor = RzColors.TextMuted,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (canSubmit) onSubmitRecover() }),
            )
            if (keyValid) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                ) {
                    RzIconView(RzIcon.CHECK, RzColors.Success, size = 15.dp)
                    Text(
                        stringResource(R.string.auth_recovery_key_ready),
                        style = MaterialTheme.typography.bodySmall,
                        color = RzColors.Success,
                    )
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImportOptionTile(
                    icon = RzIcon.UPLOAD,
                    label = stringResource(R.string.auth_import_file),
                    enabled = !ui.busy,
                    modifier = Modifier.weight(1f),
                ) {
                    importFile.launch(arrayOf("text/plain", "text/*"))
                }
                ImportOptionTile(
                    icon = RzIcon.QR,
                    label = stringResource(R.string.auth_import_qr),
                    enabled = !ui.busy,
                    modifier = Modifier.weight(1f),
                ) {
                    importQr.launch(arrayOf("image/*"))
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(RzColors.Panel.copy(alpha = 0.6f))
                    .border(1.dp, RzColors.Line, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                RzIconView(RzIcon.INFO, RzColors.SoftCyan, size = 16.dp)
                Text(
                    stringResource(R.string.auth_recover_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.TextMuted,
                )
            }

            FeedbackBanner(notice = ui.notice, error = ui.error)

            GlowButton(
                text = ui.busyLabel ?: stringResource(R.string.auth_action_recover_submit),
                onClick = onSubmitRecover,
                loading = ui.busy,
                enabled = canSubmit,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        LineButton(
            text = stringResource(R.string.auth_back_to_signin),
            onClick = onBack,
            enabled = !ui.busy,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ImportOptionTile(
    icon: RzIcon,
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(RzColors.Panel)
            .border(1.dp, RzColors.Line, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RzIconView(icon, if (enabled) RzColors.Cyan else RzColors.TextFaint, size = 16.dp)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) RzColors.TextPrimary else RzColors.TextFaint,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}
