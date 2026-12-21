package app.rankzero.android.feature.auth

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemDialog
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors

/**
 * Dedicated FLAG_SECURE presentation screen for the one-time 32-character recovery key.
 * Includes reveal/conceal, sensitive clipboard copy, SAF file export, offline QR dialog,
 * lightweight 2-group verification check, and explicit save acknowledgement.
 */
@Composable
fun RecoveryKeyScreen(
    formattedKey: String,
    username: String?,
    isOnboarding: Boolean,
    onContinue: () -> Unit,
    verificationGroups: Pair<Int, Int>? = null,
) {
    SecureScreenEffect()
    val context = LocalContext.current
    var revealed by remember { mutableStateOf(true) }
    var copiedNotice by remember { mutableStateOf<String?>(null) }
    var errorNotice by remember { mutableStateOf<String?>(null) }
    var showQr by remember { mutableStateOf(false) }
    var confirmedSaved by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val groups = remember(formattedKey) { RecoveryKeyUtils.groups(formattedKey) }
    val (idxA, idxB) = remember(formattedKey, verificationGroups) {
        verificationGroups ?: RecoveryKeyUtils.pickVerificationGroups()
    }
    var verifyA by remember { mutableStateOf("") }
    var verifyB by remember { mutableStateOf("") }

    val verifiedA = groups.getOrNull(idxA)?.equals(RecoveryKeyUtils.normalise(verifyA), ignoreCase = true) == true
    val verifiedB = groups.getOrNull(idxB)?.equals(RecoveryKeyUtils.normalise(verifyB), ignoreCase = true) == true
    val canContinue = verifiedA && verifiedB && confirmedSaved && !busy

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(RecoveryKeyUtils.exportText(formattedKey, username).toByteArray(Charsets.UTF_8))
            } ?: error("Couldn't open file")
        }.onSuccess {
            copiedNotice = "Recovery key saved securely to your chosen file."
            errorNotice = null
        }.onFailure {
            errorNotice = "We couldn't save that file. Please try copying the key instead."
        }
    }

    val qrBitmap: Bitmap? = remember(showQr, formattedKey) {
        if (showQr) runCatching { RecoveryKeyUtils.generateQrBitmap(formattedKey) }.getOrNull() else null
    }

    AuthScaffold {
        ScreenHeading(
            text = stringResource(R.string.recovery_title),
            subtitle = stringResource(R.string.recovery_subtitle),
        )

        SystemWindow(label = stringResource(R.string.recovery_window_label)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RzIconView(RzIcon.SHIELD, RzColors.Cyan, size = 18.dp)
                    Text(
                        stringResource(R.string.recovery_key_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = RzColors.SoftCyan,
                    )
                }
                Row(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { revealed = !revealed }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RzIconView(if (revealed) RzIcon.EYE_OFF else RzIcon.EYE, RzColors.Cyan, size = 16.dp)
                    Text(
                        stringResource(if (revealed) R.string.recovery_hide else R.string.recovery_reveal),
                        style = MaterialTheme.typography.labelSmall,
                        color = RzColors.Cyan,
                    )
                }
            }

            // 8 groups of 4 characters rendered in a crisp 2 × 4 monospace grid.
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(RzColors.Void.copy(alpha = 0.85f))
                    .border(1.dp, RzColors.Cyan.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(0..3, 4..7).forEach { rowRange ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowRange.forEach { idx ->
                            val grp = groups.getOrNull(idx).orEmpty()
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(RzColors.Panel)
                                    .border(1.dp, RzColors.Line, RoundedCornerShape(8.dp))
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RzColors.TextFaint,
                                )
                                Text(
                                    text = if (revealed) grp else "••••",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    letterSpacing = 1.sp,
                                    color = RzColors.TextPrimary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionTile(
                    icon = RzIcon.COPY,
                    label = stringResource(R.string.recovery_action_copy),
                    modifier = Modifier.weight(1f),
                ) {
                    RecoveryKeyUtils.copySensitive(context, formattedKey)
                    copiedNotice = "Recovery key copied. Clipboard clears automatically in 60 seconds."
                    errorNotice = null
                }
                ActionTile(
                    icon = RzIcon.DOWNLOAD,
                    label = stringResource(R.string.recovery_action_save_file),
                    modifier = Modifier.weight(1f),
                ) {
                    val fileName = "rank-zero-recovery-${username?.lowercase() ?: "key"}.txt"
                    saveLauncher.launch(fileName)
                }
                ActionTile(
                    icon = RzIcon.QR,
                    label = stringResource(R.string.recovery_action_qr),
                    modifier = Modifier.weight(1f),
                ) {
                    showQr = true
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(RzColors.Warning.copy(alpha = 0.1f))
                    .border(1.dp, RzColors.Warning.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                RzIconView(RzIcon.WARNING, RzColors.Warning, size = 18.dp)
                Text(
                    stringResource(R.string.recovery_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.TextPrimary,
                )
            }

            FeedbackBanner(notice = copiedNotice, error = errorNotice)
        }

        SystemWindow(label = stringResource(R.string.recovery_verify_title)) {
            Text(
                stringResource(R.string.recovery_verify_subtitle, idxA + 1, idxB + 1),
                style = MaterialTheme.typography.bodySmall,
                color = RzColors.TextMuted,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RzTextField(
                    value = verifyA,
                    onValueChange = { verifyA = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(4) },
                    label = stringResource(R.string.recovery_group_label, idxA + 1),
                    modifier = Modifier.weight(1f),
                    isError = verifyA.length == 4 && !verifiedA,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Next,
                    ),
                )
                RzTextField(
                    value = verifyB,
                    onValueChange = { verifyB = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(4) },
                    label = stringResource(R.string.recovery_group_label, idxB + 1),
                    modifier = Modifier.weight(1f),
                    isError = verifyB.length == 4 && !verifiedB,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .toggleable(value = confirmedSaved, role = Role.Checkbox) { confirmedSaved = it }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(
                    checked = confirmedSaved,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(checkedColor = RzColors.Cyan, checkmarkColor = RzColors.OnAccent),
                )
                Text(
                    stringResource(R.string.recovery_confirm_checkbox),
                    style = MaterialTheme.typography.bodySmall,
                    color = RzColors.TextPrimary,
                )
            }

            GlowButton(
                text = stringResource(if (isOnboarding) R.string.action_continue else R.string.action_done),
                onClick = {
                    if (canContinue) {
                        busy = true
                        onContinue()
                    }
                },
                loading = busy,
                enabled = canContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showQr) {
        SystemDialog(
            onDismiss = { showQr = false },
            dismissLabel = stringResource(R.string.action_close),
            title = stringResource(R.string.recovery_qr_title),
            text = stringResource(R.string.recovery_qr_subtitle),
        ) {
            if (qrBitmap != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(10.dp),
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.recovery_qr_a11y),
                            modifier = Modifier.size(210.dp),
                        )
                    }
                }
            } else {
                Text(
                    stringResource(R.string.recovery_qr_error),
                    color = RzColors.Danger,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ActionTile(
    icon: RzIcon,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(RzColors.Panel)
            .border(1.dp, RzColors.Line, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RzIconView(icon, RzColors.Cyan, size = 18.dp)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = RzColors.TextPrimary,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}
