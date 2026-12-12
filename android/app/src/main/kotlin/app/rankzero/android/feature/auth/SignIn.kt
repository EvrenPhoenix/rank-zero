package app.rankzero.android.feature.auth

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.rankzero.android.BuildConfig
import app.rankzero.android.R
import app.rankzero.android.ui.term
import app.rankzero.core.data.repository.PlayerRepository
import app.rankzero.core.data.repository.userMessage
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzTextField
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SignInUi(val busy: Boolean = false, val error: String? = null, val devLinkSent: Boolean = false, val devToken: String = "")

@HiltViewModel
class SignInViewModel @Inject constructor(private val player: PlayerRepository) : ViewModel() {
    private val _ui = MutableStateFlow(SignInUi())
    val ui = _ui.asStateFlow()

    /** Credential Manager "Sign in with Google" → ID token → our server. */
    fun google(context: Context, setupMessage: String) = viewModelScope.launch {
        _ui.update { it.copy(busy = true, error = null) }
        val error = try {
            val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
            val result = CredentialManager.create(context).getCredential(context, GetCredentialRequest(listOf(option)))
            val cred = result.credential
            if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                player.signInWithGoogle(GoogleIdTokenCredential.createFrom(cred.data).idToken).exceptionOrNull()?.userMessage()
            } else "Unexpected sign-in response"
        } catch (_: GetCredentialCancellationException) {
            null
        } catch (e: GetCredentialException) {
            // 28444/"developer console" = no Android OAuth client for this package + SHA-1 yet.
            if ((e.message ?: "").contains("28444") || (e.message ?: "").contains("eveloper console")) setupMessage else (e.message ?: setupMessage)
        }
        _ui.update { it.copy(busy = false, error = error) }
    }

    fun devSend(email: String) = viewModelScope.launch {
        _ui.update { it.copy(busy = true, error = null) }
        val r = player.requestMagicLink(email)
        _ui.update { it.copy(busy = false, devLinkSent = r.isSuccess, devToken = r.getOrNull()?.devToken ?: it.devToken, error = r.exceptionOrNull()?.userMessage()) }
    }

    fun devToken(t: String) = _ui.update { it.copy(devToken = t) }

    fun devVerify() = viewModelScope.launch {
        _ui.update { it.copy(busy = true, error = null) }
        val r = player.verifyMagicLink(_ui.value.devToken)
        _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage()) }
    }
}

@Composable
fun SignInScreen(vm: SignInViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val setup = stringResource(R.string.signin_google_setup)
    SignInContent(
        ui,
        showDev = BuildConfig.DEBUG,
        onGoogle = { vm.google(context, setup) },
        onDevSend = { vm.devSend(it) },
        onDevToken = { vm.devToken(it) },
        onDevVerify = { vm.devVerify() },
    )
}

/** Sign-in drawn from plain state, so screenshot tests can show it without a ViewModel. */
@Composable
internal fun SignInContent(
    ui: SignInUi,
    showDev: Boolean,
    onGoogle: () -> Unit,
    onDevSend: (String) -> Unit,
    onDevToken: (String) -> Unit,
    onDevVerify: () -> Unit,
) {
    var email by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(40.dp))
        // Who you're signing in to: the name, the promise, and the rank everyone starts at.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RankBadge(Rank.E, size = 72.dp, progress = 0f, contentDescription = "")
            Text(
                term("app_name").uppercase(),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 6.sp),
                color = RzColors.TextPrimary,
            )
            Text(term("tagline"), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
        }
        Spacer(Modifier.height(8.dp))
        SystemWindow(label = stringResource(R.string.signin_title)) {
            Text(stringResource(R.string.signin_privacy), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            GlowButton(stringResource(R.string.signin_google), onClick = onGoogle, loading = ui.busy, modifier = Modifier.fillMaxWidth())
            ui.error?.let { Text(it, color = RzColors.Warning, style = MaterialTheme.typography.bodyMedium) }
        }
        if (showDev) {
            SystemWindow(emphasis = false) {
                SystemLabel(stringResource(R.string.signin_dev_header), color = RzColors.Violet)
                RzTextField(email, { email = it }, stringResource(R.string.signin_dev_email), Modifier.fillMaxWidth())
                TextButton(onClick = { onDevSend(email) }, enabled = !ui.busy && email.contains("@")) { Text(stringResource(R.string.signin_dev_send)) }
                if (ui.devLinkSent) {
                    Text(stringResource(R.string.signin_dev_sent), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
                    RzTextField(ui.devToken, onDevToken, stringResource(R.string.signin_dev_token), Modifier.fillMaxWidth())
                    TextButton(onClick = onDevVerify, enabled = !ui.busy && ui.devToken.length > 20) { Text(stringResource(R.string.signin_dev_verify)) }
                }
            }
        }
    }
}
