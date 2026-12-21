package app.rankzero.android.feature.share

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.rankzero.android.R
import app.rankzero.android.ui.shareImage
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleName
import app.rankzero.core.designsystem.component.AvatarSigil
import app.rankzero.core.designsystem.component.AvatarSpec
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.StatusDot
import app.rankzero.core.designsystem.component.panel
import app.rankzero.core.designsystem.component.selectedFill
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.coroutines.launch

/**
 * What a share card shows (ADR-0014): the game card only. Never body data, weight,
 * check-ins or anything about other party members.
 */
data class ShareCardData(
    val username: String,
    val avatar: AvatarSpec,
    val rank: String,
    val level: Int,
    val streak: Int,
    val titleId: String?,
    /** XP into the current level, 0..1, drawn as the rank ring. */
    val xpProgress: Float = 1f,
    /** Shared from a sealed Rift. */
    val riftSealed: Boolean = false,
)

private val CardShape = RoundedCornerShape(18.dp)

/** The card: a solid surface (it is shared as an image), a faint cool depth at the top. */
private val CardFill = Brush.verticalGradient(listOf(RzColors.PanelTop, RzColors.Void))
private val TagShape = RoundedCornerShape(10.dp)

/** The card itself: a fixed width, so every share looks the same whatever the phone. */
@Composable
fun ShareCard(data: ShareCardData, modifier: Modifier = Modifier) {
    Column(
        modifier
            .width(320.dp)
            .background(CardFill, CardShape)
            .panel(CardShape, emphasis = true)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            term("app_name").uppercase(),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 4.sp),
            color = RzColors.Cyan,
        )
        Spacer(Modifier.padding(top = 4.dp))
        AvatarSigil(data.avatar, size = 96.dp)
        Text(data.username, style = MaterialTheme.typography.headlineMedium, color = RzColors.TextPrimary)
        data.titleId?.let { id ->
            app.rankzero.core.designsystem.component.OrnamentalTitleFrame(
                name = titleName(id),
                rarity = app.rankzero.core.designsystem.component.rarityForTitle(id),
                frameId = app.rankzero.core.designsystem.component.frameIdForTitle(id),
                unlocked = true,
                size = app.rankzero.core.designsystem.component.TitleFrameSize.INLINE,
            )
        }
        RankBadge(runCatching { Rank.valueOf(data.rank) }.getOrDefault(Rank.F), size = 88.dp, progress = data.xpProgress)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.status_level, data.level), style = MaterialTheme.typography.titleMedium, color = RzColors.Cyan)
            if (data.streak > 0) {
                Spacer(Modifier.width(16.dp))
                RzIconView(RzIcon.FLAME, RzColors.Warning, size = 18.dp)
                Text(stringResource(R.string.share_streak, data.streak), style = MaterialTheme.typography.titleMedium, color = RzColors.Warning)
            }
        }
        if (data.riftSealed) {
            Row(
                Modifier
                    .selectedFill(TagShape, RzColors.Azure)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(RzColors.Azure, pulsing = false)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.share_rift_sealed, term("rift")), style = MaterialTheme.typography.labelLarge, color = RzColors.TextPrimary)
            }
        }
        Spacer(Modifier.padding(top = 4.dp))
        Text(term("tagline"), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
    }
}

/** Shows the card and shares exactly what is shown, as a PNG through the share sheet. */
@Composable
fun ShareCardDialog(data: ShareCardData, onDismiss: () -> Unit) {
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ShareCard(
                data,
                Modifier.drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
            )
            GlowButton(
                stringResource(R.string.action_share),
                loading = sharing,
                onClick = {
                    if (sharing) return@GlowButton
                    sharing = true
                    scope.launch {
                        try {
                            shareImage(context, layer.toImageBitmap().asAndroidBitmap(), "rank-zero-card.png")
                        } finally {
                            sharing = false
                        }
                    }
                },
                modifier = Modifier.width(320.dp),
            )
            TextButton(onClick = onDismiss, Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_close), color = RzColors.TextMuted) }
        }
    }
}
