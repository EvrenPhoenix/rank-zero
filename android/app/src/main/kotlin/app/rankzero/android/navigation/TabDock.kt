package app.rankzero.android.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.pager.PagerState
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import app.rankzero.core.designsystem.component.panel
import app.rankzero.core.designsystem.component.reducedMotion
import app.rankzero.core.designsystem.component.rememberSystemHaptics
import app.rankzero.core.designsystem.theme.RzColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Job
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
 * The motion: smooth, critically damped springs, so a section glides in and settles without
 * stopping dead or bouncing. A tap slides across with the same feel as a swipe.
 */
private val PageSpring = spring<Float>(dampingRatio = 1f, stiffness = 300f)
private val SettleSpring = spring<Float>(dampingRatio = 1f, stiffness = 340f)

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
    // A finger sliding along the dock: the pages and the bubble glide after it, and lifting it
    // settles on the section under the finger.
    val scrub = remember { Scrub() }
    TabsFrame(
        dock = {
            TabDock(
                selected = { pager.currentPage },
                position = { pager.currentPage + pager.currentPageOffsetFraction },
                onSelect = { i -> if (i != pager.currentPage) go(i) },
                onScrubStart = { p ->
                    scrub.target = p
                    scrub.job?.cancel()
                    scrub.job = scope.launch { follow(pager, scrub, instant) }
                },
                onScrub = { p -> scrub.target = p },
                onScrubEnd = {
                    scrub.job?.cancel()
                    scrub.job = null
                    go(scrub.target.roundToInt())
                },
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

/** Where a finger on the dock is (in pages), and the job that moves the pages after it. */
private class Scrub {
    var target = 0f
    var job: Job? = null
}

/** How quickly the pages catch up with a finger on the dock: a short ease, so even a jump glides. */
private const val FollowTime = 0.05f

/**
 * Moves [pager] after the finger, frame by frame, until cancelled. Each frame closes most of the
 * gap (an exponential ease of [FollowTime]), so it feels attached to the finger yet never jumps.
 */
private suspend fun follow(pager: PagerState, scrub: Scrub, instant: Boolean) {
    pager.scroll(MutatePriority.UserInput) {
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 60 else (now - last) / 1e9f
            last = now
            val extent = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
            val at = pager.currentPage + pager.currentPageOffsetFraction
            val k = if (instant) 1f else 1f - exp(-dt / FollowTime)
            scrollBy((scrub.target - at) * k * extent)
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

/**
 * The dock in the "Obsidian" look (docs/design/ui-direction.md): a matte panel, nearly opaque since
 * pages scroll beneath it, with a crisp edge; the current section sits in a raised pill with an
 * accent edge.
 */
private val BubbleEdge = RzColors.Cyan.copy(alpha = 0.55f)
private val DockShadow = Shadow(radius = 24.dp, color = Color.Black, offset = DpOffset(0.dp, 8.dp), alpha = 0.5f)

private val IconSize = 22.dp
private val IconGap = 7.dp // between the bubble's icon and its label
private val BubblePad = 16.dp // inside the bubble, either side of icon + label
private val MinSlot = 40.dp // the narrowest a resting icon's slot may get (small phones, large text)

/** While a finger holds the dock, the indicator lifts a touch, to show the dock is held. */
private val HoldSpring = spring<Float>(dampingRatio = 1f, stiffness = 600f)
private const val HoldSwell = 0.04f

/**
 * Where everything sits in the dock for a position (the page plus how far a swipe has moved).
 * Shared by the layout and by a finger on the dock, so the bubble lands exactly under the finger.
 */
private class DockGeometry(val width: Float, private val full: FloatArray) {
    private val n = full.size

    /** Each section's open width: what its name needs, clamped to fit the dock. */
    fun full(k: Int) = full[k]

    /**
     * The section edges. The open section takes its full width; the others share the rest
     * equally. Mid-swipe the two neighbours are each partly open, so widths change smoothly.
     */
    fun edges(p: Float): FloatArray {
        val open = FloatArray(n) { (1f - abs(p - it)).coerceIn(0f, 1f) }
        var taken = 0f
        for (k in 0 until n) taken += open[k] * full[k]
        val rest = (width - taken) / (n - 1)
        val edges = FloatArray(n + 1)
        for (k in 0 until n) edges[k + 1] = edges[k] + rest + (full[k] - rest) * open[k]
        return edges
    }

    /** Where the bubble's centre is: gliding from one section's centre to the next. */
    fun centre(p: Float, edges: FloatArray = edges(p)): Float {
        val from = floor(p).toInt().coerceIn(0, n - 1)
        val to = (from + 1).coerceAtMost(n - 1)
        return lerp((edges[from] + edges[from + 1]) / 2, (edges[to] + edges[to + 1]) / 2, p - from)
    }

    /** The position that puts the bubble's centre at [x] (the inverse of [centre], by halving). */
    fun positionAt(x: Float): Float {
        var lo = 0f
        var hi = n - 1f
        if (x <= centre(lo)) return lo
        if (x >= centre(hi)) return hi
        repeat(20) {
            val mid = (lo + hi) / 2
            if (centre(mid) < x) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }
}

private class GeometryHolder {
    var geometry: DockGeometry? = null
}

/**
 * The tab dock: a floating dark capsule. Resting sections show only their icon; the current one
 * sits in a raised pill with an accent edge (the "bubble" in the code) that opens to show its
 * name beside the icon. The pill follows [position] (the pager's page plus how far a swipe has
 * moved) while it happens: it slides along, stretches slightly in between, and the names cross-fade.
 * [position] is read only while laying out and drawing, so a swipe never recomposes the dock.
 * [selected] is the page that is (or is about to be) on screen.
 *
 * A finger can also slide along the dock: [onScrubStart], [onScrub] and [onScrubEnd] report the
 * position under it (in pages), with a light tick as it crosses into each section, and the
 * pill lifts a touch while held.
 */
@Composable
internal fun TabDock(
    selected: () -> Int,
    position: () -> Float,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onScrubStart: (Float) -> Unit = {},
    onScrub: (Float) -> Unit = {},
    onScrubEnd: () -> Unit = {},
) {
    val haptics = rememberSystemHaptics()
    val instant = reducedMotion()
    val scope = rememberCoroutineScope()
    val held = remember { Animatable(0f) }
    val hold: (Boolean) -> Unit = { on -> scope.launch { if (instant) held.snapTo(if (on) 1f else 0f) else held.animateTo(if (on) 1f else 0f, HoldSpring) } }
    val start by rememberUpdatedState(onScrubStart)
    val move by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onScrubEnd)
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
    val holder = remember(openWidths) { GeometryHolder() }
    Layout(
        content = {
            Box(
                Modifier
                    .graphicsLayer {
                        val swell = 1f + HoldSwell * held.value
                        scaleX = swell
                        scaleY = swell
                    }
                    // No shadow: it moves, and a moving shadow is re-rendered every frame.
                    .background(RzColors.PanelHigh, PillShape)
                    .border(1.dp, BubbleEdge, PillShape),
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
                        // The name, whether or not it shows: a resting tab draws its name at alpha 0, and
                        // Android leaves a see-through child out of what a screen reader hears.
                        .semantics { contentDescription = labels[i] }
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
            .dropShadow(PillShape, DockShadow)
            .clip(PillShape)
            .panel(PillShape)
            .padding(8.dp)
            .selectableGroup() // screen readers say "tab, selected, 1 of 5"
            .testTag("tab_dock")
            // A finger sliding along the dock (taps still go to the tabs: this starts only past touch slop).
            .pointerInput(holder) {
                var last = -1
                fun at(x: Float) = holder.geometry?.positionAt(x) ?: 0f
                fun release() {
                    hold(false)
                    end()
                }
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val p = at(offset.x)
                        last = p.roundToInt()
                        hold(true)
                        start(p)
                    },
                    onDragEnd = ::release,
                    onDragCancel = ::release,
                ) { change, _ ->
                    change.consume()
                    val p = at(change.position.x)
                    if (p.roundToInt() != last) {
                        last = p.roundToInt()
                        haptics.tick()
                    }
                    move(p)
                }
            },
    ) { measurables, constraints ->
        val n = TABS.size
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight
        val p = position().coerceIn(0f, n - 1f)
        // The open section takes what its name needs (at least an equal share, at most what
        // leaves every resting icon MinSlot).
        val geometry = holder.geometry?.takeIf { it.width == width } ?: run {
            val maxOpen = width - (n - 1) * MinSlot.toPx()
            DockGeometry(width, FloatArray(n) { openWidths[it].coerceAtMost(maxOpen).coerceAtLeast(width / n) }).also { holder.geometry = it }
        }
        val edges = geometry.edges(p)
        val x = IntArray(n + 1) { edges[it].roundToInt() }

        // The bubble glides from one section's centre to the next, stretching as it travels.
        val from = floor(p).toInt().coerceAtMost(n - 1)
        val to = (from + 1).coerceAtMost(n - 1)
        val f = p - from
        val travel = sin(PI.toFloat() * f)
        val centre = geometry.centre(p, edges)
        val bubbleW = (lerp(geometry.full(from), geometry.full(to), f) * (1f + 0.16f * travel)).roundToInt()
        val bubbleH = (height * (1f - 0.04f * travel)).roundToInt()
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
                Modifier
                    .graphicsLayer { alpha = ((open() - 0.6f) / 0.4f).coerceIn(0f, 1f) }
                    .clearAndSetSemantics {}, // the tab says its name (contentDescription), once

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
