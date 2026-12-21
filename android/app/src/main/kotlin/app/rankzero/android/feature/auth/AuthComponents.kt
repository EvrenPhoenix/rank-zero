package app.rankzero.android.feature.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.SystemDialog
import app.rankzero.core.designsystem.theme.RzColors

/** Shared responsive, keyboard-safe container for all flagship authentication screens. */
@Composable
internal fun AuthScaffold(
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .navigationBarsPadding()
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val minH = maxHeight
        Column(
            Modifier
                .widthIn(max = 460.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minH)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = if (onBack == null) Arrangement.spacedBy(16.dp, Alignment.CenterVertically) else Arrangement.spacedBy(16.dp),
        ) {
            if (onBack != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onBack)
                            .semantics { contentDescription = "Back" },
                        contentAlignment = Alignment.Center,
                    ) {
                        RzIconView(RzIcon.BACK, RzColors.TextPrimary, size = 22.dp)
                    }
                }
            }
            content()
        }
    }
}

/** Glowing Rank Zero monogram badge. */
@Composable
internal fun AppMark(size: Dp = 88.dp) {
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        Modifier
            .size(size)
            .dropShadow(shape, Shadow(radius = 28.dp, color = RzColors.Azure, alpha = 0.38f))
            .clip(shape)
            .border(
                1.dp,
                Brush.linearGradient(listOf(RzColors.Cyan.copy(alpha = 0.65f), RzColors.Azure.copy(alpha = 0.65f))),
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, Modifier.requiredSize(size * 1.5f))
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.requiredSize(size * 1.5f))
    }
}

/** Small Obsidian assurance chip (icon + label). */
@Composable
internal fun TrustChip(icon: RzIcon, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(RzColors.Panel.copy(alpha = 0.7f))
            .border(1.dp, RzColors.Line, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RzIconView(icon, RzColors.Cyan, size = 13.dp)
        Text(label, style = MaterialTheme.typography.labelSmall, color = RzColors.TextMuted, maxLines = 1)
    }
}

/** Accessible feedback banner (icon + text + colour + polite liveRegion). */
@Composable
internal fun FeedbackBanner(notice: String?, error: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = !notice.isNullOrBlank() || !error.isNullOrBlank(),
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        val isError = !error.isNullOrBlank()
        val text = if (isError) error.orEmpty() else notice.orEmpty()
        val accent = if (isError) RzColors.Danger else RzColors.Success
        Row(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.12f))
                .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RzIconView(if (isError) RzIcon.WARNING else RzIcon.CHECK, accent, size = 18.dp)
            Text(text, style = MaterialTheme.typography.bodySmall, color = RzColors.TextPrimary)
        }
    }
}

/** Accessible live username validation indicator (never relies on colour alone). */
@Composable
internal fun UsernameStatusRow(
    status: UsernameStatus,
    onRetry: () -> Unit,
) {
    val message: String
    val color: Color
    val icon: RzIcon?
    when (status) {
        UsernameStatus.Idle -> {
            message = stringResource(R.string.auth_username_help)
            color = RzColors.TextMuted
            icon = null
        }
        UsernameStatus.Checking -> {
            message = stringResource(R.string.auth_username_checking)
            color = RzColors.SoftCyan
            icon = null
        }
        is UsernameStatus.Available -> {
            message = status.message
            color = RzColors.Success
            icon = RzIcon.CHECK
        }
        is UsernameStatus.Taken -> {
            message = status.message
            color = RzColors.Danger
            icon = RzIcon.CROSS
        }
        is UsernameStatus.Invalid -> {
            message = status.message
            color = RzColors.Danger
            icon = RzIcon.WARNING
        }
        is UsernameStatus.RateLimited -> {
            message = status.message
            color = RzColors.Warning
            icon = RzIcon.WARNING
        }
        is UsernameStatus.Error -> {
            message = status.message
            color = RzColors.Warning
            icon = RzIcon.WARNING
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            status is UsernameStatus.Checking -> CircularProgressIndicator(
                Modifier.size(14.dp),
                color = RzColors.Cyan,
                strokeWidth = 2.dp,
            )
            icon != null -> RzIconView(icon, color, size = 15.dp)
        }
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            modifier = Modifier.weight(1f),
        )
        if (status is UsernameStatus.Error || status is UsernameStatus.RateLimited) {
            Text(
                stringResource(R.string.action_retry),
                style = MaterialTheme.typography.labelSmall,
                color = RzColors.Cyan,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

/** Discreet underlined footer links for Privacy Policy and Terms of Use. */
@Composable
internal fun LegalLinksRow(onOpen: (LegalDoc) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.auth_privacy_policy),
            style = MaterialTheme.typography.bodySmall,
            color = RzColors.TextMuted,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button) { onOpen(LegalDoc.PRIVACY) }
                .padding(horizontal = 6.dp, vertical = 6.dp),
        )
        Text("·", color = RzColors.TextFaint, style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(R.string.auth_terms_of_use),
            style = MaterialTheme.typography.bodySmall,
            color = RzColors.TextMuted,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(role = Role.Button) { onOpen(LegalDoc.TERMS) }
                .padding(horizontal = 6.dp, vertical = 6.dp),
        )
    }
}

@Composable
internal fun LegalInfoDialog(doc: LegalDoc, onDismiss: () -> Unit) {
    val title = stringResource(if (doc == LegalDoc.PRIVACY) R.string.auth_privacy_policy else R.string.auth_terms_of_use)
    val body = stringResource(if (doc == LegalDoc.PRIVACY) R.string.auth_privacy_body else R.string.auth_terms_body)
    SystemDialog(
        onDismiss = onDismiss,
        dismissLabel = stringResource(R.string.action_close),
        title = title,
        text = body,
    )
}

@Composable
internal fun ScreenHeading(text: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text,
            Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
            color = RzColors.TextPrimary,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted)
        }
    }
}
