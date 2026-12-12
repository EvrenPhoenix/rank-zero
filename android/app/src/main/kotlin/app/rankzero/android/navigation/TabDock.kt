package app.rankzero.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.reducedMotion
import app.rankzero.core.designsystem.component.rememberSystemHaptics
import app.rankzero.core.designsystem.theme.RzColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

internal data class Tab(val label: Int, val icon: RzIcon)

/** The five main sections, in pager order (swipe left/right moves one along). */
internal val TABS = listOf(
    Tab(R.string.tab_today, RzIcon.TODAY),
    Tab(R.string.tab_status, RzIcon.STATUS),
    Tab(app.rankzero.core.designsystem.R.string.term_party, RzIcon.PARTY), // game word, from game-strings
    Tab(R.string.tab_titles, RzIcon.TITLES),
    Tab(R.string.tab_settings, RzIcon.SETTINGS),
)

/**
 * The motion: soft springs, so a section glides in, slows and settles like a bubble rather than
 * stopping dead. A tap slides across with the same feel as a swipe; the selected icon pops with
 * a small bounce.
 */
private val PageSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 280f)
private val SettleSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 320f)
private val PopSpring = spring<Float>(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)

private val DockShape = RoundedCornerShape(percent = 50)
private val DockFill = Brush.verticalGradient(listOf(RzColors.PanelTop.copy(alpha = 0.97f), RzColors.Abyss.copy(alpha = 0.97f)))
private val DockEdge = Brush.linearGradient(
    0f to RzColors.Cyan.copy(alpha = 0.5f),
    0.5f to RzColors.Violet.copy(alpha = 0.3f),
    1f to RzColors.Violet.copy(alpha = 0.5f),
)

/**
 * The five sections as pages: swipe sideways to move between them, or tap the dock. The dock's
 * lens follows the swipe as it happens. Back on any other section returns to the first (Today).
 * Each page's ViewModel is scoped to the surrounding destination, so its state survives paging.
 */
@Composable
internal fun SwipeTabs(page: @Composable (Int) -> Unit) {
    val pager = rememberPagerState { TABS.size }
    val scope = rememberCoroutineScope()
    val instant = reducedMotion()
    val go: (Int) -> Unit = { i -> scope.launch { if (instant) pager.scrollToPage(i) else pager.animateScrollToPage(i, animationSpec = PageSpring) } }
    BackHandler(enabled = pager.currentPage != 0) { go(0) }
    TabsFrame(
        dock = {
            TabDock(
                selected = { pager.currentPage },
                position = { pager.currentPage + pager.currentPageOffsetFraction },
                onSelect = { i -> if (i != pager.currentPage) go(i) },
            )
        },
    ) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize(),
            beyondViewportPageCount = 1, // the neighbours are ready before a swipe starts
            flingBehavior = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = if (instant) tween(0) else SettleSpring),
            key = { it },
        ) { page(it) }
    }
}

private val PageFade = Brush.verticalGradient(listOf(Color.Transparent, RzColors.Void.copy(alpha = 0.9f)))

/**
 * The main screen's frame: [pages] above, [dock] below. Pages fade out just above the dock
 * instead of being cut off by a hard edge, and don't pad for the gesture bar (the dock does).
 * Shared with the screenshot tests.
 */
@Composable
internal fun TabsFrame(dock: @Composable () -> Unit, pages: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.navigationBars)) {
            pages()
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp).background(PageFade))
        }
        dock()
    }
}

/**
 * The tab dock: a floating Halo pill (gradient fill, cyan-to-violet edge, soft violet glow) with
 * a glowing lens behind the current section. The lens follows [position] (the pager's page plus
 * how far a swipe has moved), read only while drawing, so it glides with the finger without
 * recomposing anything. [selected] is the page that is (or is about to be) on screen.
 */
@Composable
internal fun TabDock(selected: () -> Int, position: () -> Float, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberSystemHaptics()
    val instant = reducedMotion()
    val current = selected()
    Box(
        modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(64.dp)
            .dropShadow(DockShape, Shadow(radius = 22.dp, color = RzColors.Violet, alpha = 0.22f))
            .clip(DockShape)
            .background(DockFill)
            .border(1.dp, DockEdge, DockShape),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp)
                .drawBehind { drawLens(position(), TABS.size) }
                .selectableGroup(), // screen readers say "tab, selected, 1 of 5"
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TABS.forEachIndexed { i, tab ->
                val on = i == current
                val tint by animateColorAsState(if (on) RzColors.Cyan else RzColors.TextMuted, tween(180), label = "tabTint")
                val lift by animateFloatAsState(if (on) 1f else 0f, if (instant) tween(0) else PopSpring, label = "tabLift")
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(DockShape)
                        .selectable(selected = on, role = Role.Tab) {
                            if (!on) haptics.tick()
                            onSelect(i)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // The current icon grows a touch and rises a hair, so the lens reads as "this one".
                    RzIconView(
                        tab.icon,
                        tint,
                        Modifier.graphicsLayer {
                            val s = 1f + 0.12f * lift
                            scaleX = s
                            scaleY = s
                            translationY = -1.5f.dp.toPx() * lift
                        },
                        size = 22.dp,
                    )
                    Text(
                        stringResource(tab.label),
                        Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (on) RzColors.TextPrimary else RzColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * The lens: a soft glow, a cyan-to-violet capsule and its fine edge, centred on [position]. On
 * its way between two sections it stretches like a bubble (wider, a touch flatter) and rounds
 * back as it arrives.
 */
private fun DrawScope.drawLens(position: Float, count: Int) {
    val slot = size.width / count
    val p = position.coerceIn(0f, count - 1f)
    val travel = sin(PI.toFloat() * (p - floor(p))) // 0 on a section, 1 halfway between two
    val inset = 3.dp.toPx()
    val top = 7.dp.toPx()
    val w = (slot - inset * 2) * (1f + 0.45f * travel)
    val h = (size.height - top * 2) * (1f - 0.1f * travel)
    val center = Offset(p * slot + slot / 2, size.height / 2)
    val left = center.x - w / 2
    val y = center.y - h / 2
    drawCircle(
        Brush.radialGradient(listOf(RzColors.Cyan.copy(alpha = 0.16f), Color.Transparent), center, radius = h),
        radius = h,
        center = center,
    )
    val fill = Brush.horizontalGradient(listOf(RzColors.Cyan.copy(alpha = 0.16f), RzColors.Violet.copy(alpha = 0.2f)), startX = left, endX = left + w)
    val edge = Brush.horizontalGradient(listOf(RzColors.Cyan.copy(alpha = 0.6f), RzColors.Violet.copy(alpha = 0.5f)), startX = left, endX = left + w)
    val corner = CornerRadius(h / 2)
    drawRoundRect(fill, Offset(left, y), Size(w, h), corner)
    drawRoundRect(edge, Offset(left, y), Size(w, h), corner, style = Stroke(1.dp.toPx()))
}
