package app.rankzero.android.feature.auth

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.theme.RzColors

/** Returns true when this device can prompt for strong biometrics or a screen lock credential. */
fun canUseBiometricAppLock(context: Context): Boolean {
    val bm = BiometricManager.from(context)
    val allowed = BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    return bm.canAuthenticate(allowed) == BiometricManager.BIOMETRIC_SUCCESS
}

/** Shows the native biometric/screen-lock prompt against the host [FragmentActivity]. */
fun promptBiometricUnlock(
    context: Context,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    val activity = context.findActivity() as? FragmentActivity
    if (activity == null) {
        onError("Biometric unlock isn't available right now.")
        return
    }
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    onError(errString.toString())
                }
            }
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setAllowedAuthenticators(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        )
        .build()
    prompt.authenticate(info)
}

/** Full-screen Obsidian lock gate covering app content while biometric app lock is active. */
@Composable
fun BiometricLockGate(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    val title = stringResource(R.string.lock_prompt_title)
    val subtitle = stringResource(R.string.lock_prompt_subtitle)

    val trigger = {
        error = null
        promptBiometricUnlock(
            context = context,
            title = title,
            subtitle = subtitle,
            onSuccess = onUnlocked,
            onError = { error = it },
        )
    }

    LaunchedEffect(Unit) { trigger() }

    Column(
        Modifier
            .fillMaxSize()
            .background(RzColors.Void)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RzIconView(RzIcon.LOCK, RzColors.Cyan, Modifier.size(48.dp), size = 48.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.lock_screen_title),
            style = MaterialTheme.typography.headlineMedium,
            color = RzColors.TextPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.lock_screen_body),
            style = MaterialTheme.typography.bodyMedium,
            color = RzColors.TextMuted,
            textAlign = TextAlign.Center,
        )
        if (!error.isNullOrBlank()) {
            Spacer(Modifier.height(16.dp))
            FeedbackBanner(notice = null, error = error)
        }
        Spacer(Modifier.height(28.dp))
        GlowButton(
            text = stringResource(R.string.lock_action_unlock),
            onClick = trigger,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
