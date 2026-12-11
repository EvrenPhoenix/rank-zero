package app.rankzero.android.feature.celebration

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.shareImage
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.repository.Celebration
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull
private fun JsonObject.int(k: String) = this[k]?.jsonPrimitive?.intOrNull

@Composable
fun CelebrationOverlay(c: Celebration, onDismiss: () -> Unit) {
    when (c.type) {
        "rank_up" -> RankUp(c.data, onDismiss)
        "stage_up" -> Notice(stringResource(R.string.celebrate_stage_up, exerciseName(c.data.str("exerciseId") ?: "")), systemLine("stage_up"), onDismiss)
        "title_unlocked" -> Notice(stringResource(R.string.celebrate_title, titleName(c.data.str("titleId") ?: "")), null, onDismiss)
        "level_up" -> Notice(stringResource(R.string.celebrate_level, c.data.int("to") ?: 0), null, onDismiss)
        else -> LaunchedEffect(c.id) { onDismiss() }
    }
}

@Composable
private fun Notice(title: String, body: String?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, color = RzColors.Cyan) },
        text = body?.let { { Text(it) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_continue)) } },
        containerColor = RzColors.Panel,
    )
}

/** Full-screen rank-up sequence + a shareable before/after card. */
@Composable
private fun RankUp(data: JsonObject, onDismiss: () -> Unit) {
    val from = data.str("from") ?: "E"
    val to = data.str("to") ?: "D"
    val before = data["statsBefore"]?.jsonObject
    val after = data["statsAfter"]?.jsonObject
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(1400)) }
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().background(RzColors.Void.copy(alpha = 0.96f)).safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(
                Modifier.drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }.background(RzColors.Void).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(term("rank_up").uppercase(), style = MaterialTheme.typography.labelLarge, color = RzColors.Violet)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    RankBadge(Rank.valueOf(from), size = 64.dp, modifier = Modifier.graphicsLayer { alpha = 1f - reveal.value * 0.6f })
                    Text("→", style = MaterialTheme.typography.displaySmall, color = RzColors.TextMuted)
                    RankBadge(Rank.valueOf(to), size = 110.dp, modifier = Modifier.graphicsLayer { scaleX = 0.5f + reveal.value / 2; scaleY = 0.5f + reveal.value / 2; alpha = reveal.value })
                }
                Text(systemLine("rank_up_line"), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary)
                if (before != null && after != null) {
                    SystemWindow(modifier = Modifier.fillMaxWidth()) {
                        listOf("strength", "endurance", "agility", "vitality", "level").forEach { k ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(if (k == "level") term("level") else term("stat_$k"), color = RzColors.TextMuted)
                                Text("${before.int(k)} → ${after.int(k)}", color = RzColors.Cyan, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Text(term("app_name") + " · " + term("tagline"), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
            }
            GlowButton(stringResource(R.string.action_share), onClick = { scope.launch { shareImage(context, layer.toImageBitmap().asAndroidBitmap(), "rank-up.png") } }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_continue)) }
        }
    }
}
