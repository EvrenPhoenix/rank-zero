package app.rankzero.android.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rankzero.core.designsystem.component.reducedMotion

/** Host switching between Welcome, Create account, Sign in, and Account recovery with smooth transitions. */
@Composable
fun AuthFlowScreen(vm: AuthViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val instant = reducedMotion()

    BackHandler(enabled = ui.mode != AuthScreenMode.WELCOME && !ui.busy) {
        vm.navigate(if (ui.mode == AuthScreenMode.RECOVER) AuthScreenMode.SIGN_IN else AuthScreenMode.WELCOME)
    }

    AnimatedContent(
        targetState = ui.mode,
        transitionSpec = {
            if (instant) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            else fadeIn(tween(180)) togetherWith fadeOut(tween(140))
        },
        label = "auth_mode",
    ) { mode ->
        when (mode) {
            AuthScreenMode.WELCOME -> WelcomeContent(
                onCreateAccount = { vm.navigate(AuthScreenMode.CREATE_ACCOUNT) },
                onSignIn = { vm.navigate(AuthScreenMode.SIGN_IN) },
                onRecoverAccount = { vm.navigate(AuthScreenMode.RECOVER) },
                onOpenLegal = { vm.openLegal(it) },
            )
            AuthScreenMode.CREATE_ACCOUNT -> CreateAccountContent(
                ui = ui,
                onBack = { vm.navigate(AuthScreenMode.WELCOME) },
                onUsernameChange = vm::onUsernameChanged,
                onRetryAvailability = vm::retryAvailabilityCheck,
                onCreateAccount = { vm.createAccount(context) },
                onGoSignIn = { vm.navigate(AuthScreenMode.SIGN_IN) },
                onOpenLegal = { vm.openLegal(it) },
            )
            AuthScreenMode.SIGN_IN -> SignInPasskeyContent(
                ui = ui,
                onBack = { vm.navigate(AuthScreenMode.WELCOME) },
                onSignInWithPasskey = { vm.signInWithPasskey(context) },
                onGoRecover = { vm.navigate(AuthScreenMode.RECOVER) },
                onGoCreateAccount = { vm.navigate(AuthScreenMode.CREATE_ACCOUNT) },
                onOpenLegal = { vm.openLegal(it) },
            )
            AuthScreenMode.RECOVER -> RecoverAccountContent(
                ui = ui,
                onBack = { vm.navigate(AuthScreenMode.SIGN_IN) },
                onUsernameChange = vm::onUsernameChanged,
                onRecoveryKeyChange = vm::onRecoveryKeyChanged,
                onImportedContent = vm::applyImportedRecoveryKey,
                onImportError = { vm.applyImportedRecoveryKey("") },
                onSubmitRecover = { vm.recoverAccount(context) },
            )
        }
    }

    ui.legalDialog?.let { doc ->
        LegalInfoDialog(doc = doc, onDismiss = { vm.openLegal(null) })
    }
}
