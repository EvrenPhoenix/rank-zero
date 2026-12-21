package app.rankzero.android.feature.celebration

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.android.ui.exerciseName
import app.rankzero.android.ui.shareImage
import app.rankzero.android.ui.systemLine
import app.rankzero.android.ui.term
import app.rankzero.android.ui.titleDesc
import app.rankzero.android.ui.titleName
import app.rankzero.core.data.repository.Celebration
import app.rankzero.core.designsystem.component.GlowButton
import app.rankzero.core.designsystem.component.LineButton
import app.rankzero.core.designsystem.component.Rank
import app.rankzero.core.designsystem.component.RankBadge
import app.rankzero.core.designsystem.component.SystemLabel
import app.rankzero.core.designsystem.component.SystemWindow
import app.rankzero.core.designsystem.component.systemBackdrop
import app.rankzero.core.designsystem.component.tapAnywhere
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
fun CelebrationOverlay(c: Celebration, onDismiss: () -> Unit, onEquipTitle: (String) -> Unit = {}) {
    when (c.type) {
        "rank_up" -> RankUp(c.data, onDismiss)
        "stage_up" -> Notice(
            label = stringResource(R.string.celebrate_stage_label),
            title = stringResource(R.string.celebrate_stage_up, exerciseName(c.data.str("exerciseId") ?: "")),
            body = systemLine("stage_up"),
            onDismiss = onDismiss,
        )
        "title_unlocked" -> {
            val id = c.data.str("titleId") ?: ""
            Notice(
                label = stringResource(R.string.celebrate_title_label),
                title = titleName(id),
                body = titleDesc(id),
                onDismiss = onDismiss,
                // Wear it right away, or keep going: the Titles tab can change it any time.
                primary = stringResource(R.string.celebrate_equip) to { onEquipTitle(id); onDismiss() },
                titleFrameId = id,
            )
        }
        "level_up" -> Notice(
            label = stringResource(R.string.celebrate_level_label),
            title = stringResource(R.string.celebrate_level, c.data.int("to") ?: 0),
            body = systemLine("level_up"),
            onDismiss = onDismiss,
        )
        else -> LaunchedEffect(c.id) { onDismiss() }
    }
}

/**
 * A small win in the app's own look: a glowing window over a dimmed screen. Tapping outside or
 * Back dismisses it. [primary] adds a main action (e.g. "Equip"); Continue then becomes secondary.
 */
@Composable
private fun Notice(
    label: String,
    title: String,
    body: String?,
    onDismiss: () -> Unit,
    primary: Pair<String, () -> Unit>? = null,
    titleFrameId: String? = null,
) {
    BackHandler(onBack = onDismiss)
    Box(
        Modifier
            .fillMaxSize()
            .background(RzColors.Void.copy(alpha = 0.88f))
            // Touch only: a screen reader hears the window and its buttons (and Back closes it too).
            .tapAnywhere(onDismiss)
            .semantics { paneTitle = label }
            .safeDrawingPadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        SystemWindow(
            label = label,
            emphasis = true,
            solid = true,
            // Taps on the window itself don't fall through to the dimmed backdrop.
            modifier = Modifier.fillMaxWidth().tapAnywhere {},
        ) {
            if (titleFrameId != null) {
                app.rankzero.core.designsystem.component.OrnamentalTitleFrame(
                    name = title,
                    rarity = app.rankzero.core.designsystem.component.rarityForTitle(titleFrameId),
                    frameId = app.rankzero.core.designsystem.component.frameIdForTitle(titleFrameId),
                    unlocked = true,
                    size = app.rankzero.core.designsystem.component.TitleFrameSize.PREVIEW,
                    playSheen = true,
                    modifier = Modifier.semantics { heading() }.padding(vertical = 4.dp),
                )
            } else {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = RzColors.Cyan)
            }
            body?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = RzColors.TextMuted) }
            if (primary != null) {
                GlowButton(primary.first, onClick = primary.second, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                LineButton(stringResource(R.string.action_continue), onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            } else {
                GlowButton(stringResource(R.string.action_continue), onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
    }
}

/** Full-screen rank-up sequence + a shareable before/after card. */
@Composable
private fun RankUp(data: JsonObject, onDismiss: () -> Unit) {
    // An unknown rank (a newer server) falls back instead of crashing the celebration.
    val from = data.str("from")?.let { runCatching { Rank.valueOf(it) }.getOrNull() } ?: Rank.F
    val to = data.str("to")?.let { runCatching { Rank.valueOf(it) }.getOrNull() } ?: Rank.E
    val before = data["statsBefore"]?.jsonObject
    val after = data["statsAfter"]?.jsonObject
    val reveal = remember { Animatable(0f) }
    // The new badge comes into focus: one smooth reveal, no bounce.
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
    val layer = rememberGraphicsLayer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { androidx.compose.runtime.mutableStateOf(false) }
    val rankUp = term("rank_up")
    val rankWord = term("rank")
    val change = stringResource(R.string.a11y_from_to, "$rankWord ${from.name}", "$rankWord ${to.name}")
    // Full screen on the System backdrop; the shared card is what's on screen, put on its own background (onBackdrop).
    Box(Modifier.fillMaxSize().systemBackdrop().safeDrawingPadding().semantics { paneTitle = rankUp }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The captured card keeps the screen's 20dp margins, so the shared image has its own frame.
            Column(
                Modifier.fillMaxWidth().drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SystemLabel(rankUp, color = RzColors.Azure)
                // Heard once: "Rank F to Rank E".
                Row(Modifier.clearAndSetSemantics { text = AnnotatedString(change) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    RankBadge(from, size = 64.dp, modifier = Modifier.graphicsLayer { alpha = 1f - reveal.value.coerceIn(0f, 1f) * 0.6f })
                    Text("→", style = MaterialTheme.typography.displaySmall, color = RzColors.TextMuted)
                    RankBadge(to, size = 110.dp, modifier = Modifier.graphicsLayer { scaleX = 0.8f + reveal.value * 0.2f; scaleY = 0.8f + reveal.value * 0.2f; alpha = reveal.value.coerceIn(0f, 1f) })
                }
                Text(systemLine("rank_up_line"), style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary, textAlign = TextAlign.Center)
                if (before != null && after != null) {
                    SystemWindow(modifier = Modifier.fillMaxWidth()) {
                        listOf("strength", "endurance", "agility", "vitality", "level").forEach { k ->
                            val name = if (k == "level") term("level") else term("stat_$k")
                            val spoken = "$name: " + stringResource(R.string.a11y_from_to, "${before.int(k)}", "${after.int(k)}")
                            // The old value quiet, the new one bright: the change reads at a glance (and is heard as "Strength: 6 to 7").
                            Row(Modifier.fillMaxWidth().clearAndSetSemantics { text = AnnotatedString(spoken) }, verticalAlignment = Alignment.CenterVertically) {
                                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = RzColors.TextMuted)
                                Text(
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(color = RzColors.TextMuted)) { append("${before.int(k)}") }
                                        withStyle(SpanStyle(color = RzColors.TextFaint, baselineShift = BaselineShift(0.12f))) { append("  →  ") }
                                        withStyle(SpanStyle(color = RzColors.Cyan, fontWeight = FontWeight.SemiBold)) { append("${after.int(k)}") }
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }
                Text(term("app_name") + " · " + term("tagline"), style = MaterialTheme.typography.labelSmall, color = RzColors.TextFaint)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlowButton(
                    stringResource(R.string.action_share),
                    loading = sharing,
                    onClick = {
                        if (sharing) return@GlowButton
                        sharing = true
                        scope.launch {
                            try {
                                val card = layer.toImageBitmap().asAndroidBitmap()
                                val composed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { onBackdrop(card) }
                                try {
                                    shareImage(context, composed, "rank-up.png")
                                } finally {
                                    composed.recycle()
                                }
                            } finally {
                                sharing = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                LineButton(stringResource(R.string.action_continue), onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** The shared card on its own dark background (on screen it sits on the screen's backdrop, so it is captured clear). */
private fun onBackdrop(card: Bitmap): Bitmap {
    // A hardware bitmap can't be drawn on a software canvas: copy it first.
    val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && card.config == Bitmap.Config.HARDWARE
    val source = if (isHardware) card.copy(Bitmap.Config.ARGB_8888, false) else card
    try {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val backdrop = android.graphics.Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                out.height.toFloat(),
                intArrayOf(0xFF0E1726.toInt(), RzColors.Void.toArgb()),
                floatArrayOf(0f, 0.7f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, out.width.toFloat(), out.height.toFloat(), backdrop)
        canvas.drawBitmap(source, 0f, 0f, null)
        return out
    } finally {
        if (isHardware) source.recycle()
    }
}
