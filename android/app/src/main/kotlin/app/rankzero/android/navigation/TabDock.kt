package app.rankzero.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.rankzero.android.R
import app.rankzero.core.designsystem.component.LocalOnScreen
import app.rankzero.core.designsystem.component.RzIcon
import app.rankzero.core.designsystem.component.RzIconView
import app.rankzero.core.designsystem.component.reducedMotion
import app.rankzero.core.designsystem.component.rememberSystemHaptics
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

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
 * stopping dead. A tap slides across with the same feel as a swipe.
 */
private val PageSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 280f)
private val SettleSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 320f)

/**
 * The five sections as pages: swipe sideways to move between them, or tap the dock. The dock's
 * bubble follows the swipe as it happens. Back on any other section returns to the first (Today).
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
        ) { index ->
            // Neighbour pages are kept ready but not drawn: pause their loops until they slide in.
            val onScreen by remember(index) {
                derivedStateOf { abs(index - (pager.currentPage + pager.currentPageOffsetFraction)) < 1f }
            }
            CompositionLocalProvider(LocalOnScreen provides onScreen) { page(index) }
        }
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

private val PillShape = RoundedCornerShape(percent = 50)

/** Dark glass: a deep fill, lit from above by a fine edge that fades as it goes down. */
private val DockFill = Brush.verticalGradient(listOf(RzColors.PanelTop.copy(alpha = 0.95f), RzColors.Abyss.copy(alpha = 0.97f)))
private val DockEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f)))

/** The bubble: the primary button's gradient, a soft sheen on its upper half and a neon glow. */
private val BubbleFill = Brush.horizontalGradient(listOf(RzColors.ButtonStart, RzColors.ButtonEnd))
private val BubbleSheen = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.2f), 0.55f to Color.Transparent)

private val IconSize = 22.dp
private val IconGap = 7.dp // between the bubble's icon and its label
private val BubblePad = 16.dp // inside the bubble, either side of icon + label
private val MinSlot = 40.dp // the narrowest a resting icon's slot may get (small phones, large text)

/**
 * The tab dock: a floating dark-glass capsule. Resting sections show only their icon; the
 * current one sits in a glowing gradient bubble that opens to show its name beside the icon.
 * The bubble follows [position] (the pager's page plus how far a swipe has moved) while it
 * happens: it slides along, stretches a little in between like a bubble, and the names cross-fade.
 * [position] is read only while laying out and drawing, so a swipe never recomposes the dock.
 * [selected] is the page that is (or is about to be) on screen.
 */
@Composable
internal fun TabDock(selected: () -> Int, position: () -> Float, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberSystemHaptics()
    val current = selected()
    val labels = TABS.map { stringResource(it.label) }
    val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // How wide each section's bubble is when fully open: icon, gap, name and padding.
    val openWidths = remember(labels, labelStyle, density) {
        val fixed = with(density) { (IconSize + IconGap + BubblePad * 2).toPx() }
        FloatArray(TABS.size) { fixed + measurer.measure(labels[it], labelStyle, maxLines = 1, softWrap = false).size.width }
    }
    Layout(
        content = {
            Box(
                Modifier
                    .dropShadow(PillShape, Shadow(radius = 16.dp, color = RzColors.Cyan, alpha = 0.32f))
                    .dropShadow(PillShape, Shadow(radius = 10.dp, color = RzColors.Violet, offset = DpOffset(0.dp, 4.dp), alpha = 0.3f))
                    .background(BubbleFill, PillShape)
                    .background(BubbleSheen, PillShape),
            )
            TABS.forEachIndexed { i, tab ->
                val on = i == current
                TabItem(
                    tab.icon,
                    labels[i],
                    labelStyle,
                    open = { (1f - abs(position() - i)).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .clip(PillShape)
                        .selectable(selected = on, role = Role.Tab) {
                            if (!on) haptics.tick()
                            onSelect(i)
                        },
                )
            }
        },
        modifier = modifier
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 12.dp)
            .fillMaxWidth()
            .height(64.dp)
            .dropShadow(PillShape, Shadow(radius = 24.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = 0.5f))
            .dropShadow(PillShape, Shadow(radius = 28.dp, color = RzColors.Violet, alpha = 0.12f))
            .clip(PillShape)
            .background(DockFill)
            .border(1.dp, DockEdge, PillShape)
            .padding(8.dp)
            .selectableGroup(), // screen readers say "tab, selected, 1 of 5"
    ) { measurables, constraints ->
        val n = TABS.size
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight
        val p = position().coerceIn(0f, n - 1f)
        // The open section takes what its name needs (at least an equal share, at most what
        // leaves every resting icon MinSlot); the others share the rest equally. Mid-swipe the two
        // neighbours are each partly open, so widths change smoothly.
        val open = FloatArray(n) { (1f - abs(p - it)).coerceIn(0f, 1f) }
        val maxOpen = width - (n - 1) * MinSlot.toPx()
        val full = FloatArray(n) { openWidths[it].coerceAtMost(maxOpen).coerceAtLeast(width / n) }
        var taken = 0f
        for (k in 0 until n) taken += open[k] * full[k]
        val rest = (width - taken) / (n - 1)
        val edges = FloatArray(n + 1)
        for (k in 0 until n) edges[k + 1] = edges[k] + rest + (full[k] - rest) * open[k]
        val x = IntArray(n + 1) { edges[it].roundToInt() }

        // The bubble glides from one section's centre to the next, stretching as it travels.
        val from = floor(p).toInt().coerceAtMost(n - 1)
        val to = (from + 1).coerceAtMost(n - 1)
        val f = p - from
        val travel = sin(PI.toFloat() * f)
        val centre = lerp((edges[from] + edges[from + 1]) / 2, (edges[to] + edges[to + 1]) / 2, f)
        val bubbleW = (lerp(full[from], full[to], f) * (1f + 0.28f * travel)).roundToInt()
        val bubbleH = (height * (1f - 0.08f * travel)).roundToInt()
        val bubble = measurables[0].measure(Constraints.fixed(bubbleW, bubbleH))
        val items = List(n) { k -> measurables[k + 1].measure(Constraints.fixed(x[k + 1] - x[k], height)) }
        layout(width.roundToInt(), height) {
            bubble.place((centre - bubbleW / 2f).roundToInt(), (height - bubbleH) / 2)
            items.forEachIndexed { k, item -> item.place(x[k], 0) }
        }
    }
}

/**
 * One section in the dock. Resting ([open] = 0) it is a muted icon in the middle of its slot;
 * open ([open] = 1) it is a white icon with the section's name beside it, centred together.
 * In between the icon slides over and the colours and name cross-fade (all in layout and draw).
 */
@Composable
private fun TabItem(icon: RzIcon, label: String, style: TextStyle, open: () -> Float, modifier: Modifier) {
    Layout(
        content = {
            Box {
                RzIconView(icon, RzColors.TextMuted, Modifier.graphicsLayer { alpha = 1f - open() }, size = IconSize)
                RzIconView(icon, Color.White, Modifier.graphicsLayer { alpha = open() }, size = IconSize)
            }
            // The name shows only once its section is mostly open, so names never crowd mid-swipe.
            Text(
                label,
                Modifier.graphicsLayer { alpha = ((open() - 0.6f) / 0.4f).coerceIn(0f, 1f) },
                style = style,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        },
        modifier = modifier.clipToBounds(),
    ) { (iconM, labelM), constraints ->
        val iconP = iconM.measure(Constraints())
        val labelP = labelM.measure(Constraints())
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        layout(w, h) {
            val gap = IconGap.toPx()
            val together = iconP.width + gap + labelP.width
            val left = lerp((w - iconP.width) / 2f, (w - together) / 2f, open())
            iconP.place(left.roundToInt(), (h - iconP.height) / 2)
            labelP.place((left + iconP.width + gap).roundToInt(), (h - labelP.height) / 2)
        }
    }
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
