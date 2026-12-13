package app.rankzero.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * [content] with an action at the end of the line ([trailing]: a button, a tag), laid out so
 * that large text sizes never break a word of either across lines.
 *
 * Side by side, the content first keeps the width it needs on one line, up to [contentShare] of
 * the row; the action gets what it needs of the rest and wraps its own label inside that if it
 * must; the content fills whatever is left. Neither gets less than its longest word. When even
 * that does not fit (very large text on a narrow phone), the action moves below the content, at
 * the end. At normal text sizes this looks like a plain row with the action pushed to the end,
 * both centred vertically.
 */
@Composable
fun ContentWithTrailing(
    modifier: Modifier = Modifier,
    gap: Dp = 12.dp,
    contentShare: Float = 0.6f,
    trailing: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Layout(contents = listOf(content, trailing), modifier = modifier) { (contentParts, trailingParts), constraints ->
        val gapPx = gap.roundToPx()
        val main = contentParts.firstOrNull()
        val end = trailingParts.firstOrNull()
        val mainMax = main?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            mainMax + gapPx + (end?.maxIntrinsicWidth(Constraints.Infinity) ?: 0)
        }
        // The narrowest each side can be without breaking a word.
        val mainMin = main?.minIntrinsicWidth(Constraints.Infinity) ?: 0
        val endMin = end?.minIntrinsicWidth(Constraints.Infinity) ?: 0
        if (end != null && mainMin + gapPx + endMin > width) {
            val placed = main?.measure(Constraints.fixedWidth(width))
            val action = end.measure(Constraints(maxWidth = width))
            val top = placed?.let { it.height + gapPx } ?: 0
            val height = (top + action.height).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                placed?.placeRelative(0, 0)
                action.placeRelative(width - action.width, top)
            }
        } else {
            val action = end?.let { t ->
                val kept = minOf(mainMax, (width * contentShare).toInt())
                t.measure(Constraints(maxWidth = (width - kept - gapPx).coerceIn(endMin, width - mainMin - gapPx)))
            }
            val mainWidth = (width - (action?.let { it.width + gapPx } ?: 0)).coerceAtLeast(0)
            val placed = main?.measure(Constraints.fixedWidth(mainWidth))
            val height = maxOf(placed?.height ?: 0, action?.height ?: 0).coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                placed?.placeRelative(0, (height - placed.height) / 2)
                action?.placeRelative(width - action.width, (height - action.height) / 2)
            }
        }
    }
}
