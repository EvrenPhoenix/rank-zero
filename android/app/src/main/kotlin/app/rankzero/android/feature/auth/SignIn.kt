package app.rankzero.android.feature.auth

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
    fun google(context: Context, setupMessage: String) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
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
    }

    fun devSend(email: String) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = player.requestMagicLink(email)
            _ui.update { it.copy(busy = false, devLinkSent = r.isSuccess, devToken = r.getOrNull()?.devToken ?: it.devToken, error = r.exceptionOrNull()?.userMessage()) }
        }
    }

    fun devToken(t: String) = _ui.update { it.copy(devToken = t) }

    fun devVerify() {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val r = player.verifyMagicLink(_ui.value.devToken)
            _ui.update { it.copy(busy = false, error = r.exceptionOrNull()?.userMessage()) }
        }
    }
}

@Composable
fun SignInScreen(vm: SignInViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val setup = stringResource(R.string.signin_google_setup)
    SignInContent(
        ui,
        showDev = BuildConfig.DEV_SIGN_IN,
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
    // The brand floats in the space above, the sign-in sits at the bottom within thumb reach;
    // on a short screen (or with the test sign-in open) it all scrolls.
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(0.dp))
            // Who you're signing in to: the app's own icon, the name and the promise.
            Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AppMark()
                Text(
                    term("app_name").uppercase(),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 6.sp),
                    color = RzColors.TextPrimary,
                )
                Text(term("tagline"), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
            }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SystemWindow(label = stringResource(R.string.signin_title)) {
                    Text(stringResource(R.string.signin_privacy), style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
                    GlowButton(stringResource(R.string.signin_google), onClick = onGoogle, loading = ui.busy, modifier = Modifier.fillMaxWidth())
                    ui.error?.let { Text(it, color = RzColors.Warning, style = MaterialTheme.typography.bodyMedium) }
                }
                if (showDev) {
                    SystemWindow(emphasis = false) {
                        SystemLabel(stringResource(R.string.signin_dev_header), color = RzColors.Azure)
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
    }
}

/**
 * The app icon as the home screen shows it (Evren's monogram on its glow), in the panels'
 * rounded-square shape with the Halo edge and a soft violet glow. Decorative: the name follows.
 */
@Composable
private fun AppMark() {
    val shape = RoundedCornerShape(26.dp)
    Box(
        Modifier
            .size(84.dp)
            .dropShadow(shape, Shadow(radius = 28.dp, color = RzColors.Azure, alpha = 0.35f))
            .clip(shape)
            .border(1.dp, Brush.linearGradient(listOf(RzColors.Cyan.copy(alpha = 0.6f), RzColors.Azure.copy(alpha = 0.6f))), shape),
        contentAlignment = Alignment.Center,
    ) {
        // Adaptive icon layers are 108dp with a 72dp visible zone: scale by 1.5 so the tile shows what a launcher shows.
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, Modifier.requiredSize(126.dp))
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.requiredSize(126.dp))
    }
}
