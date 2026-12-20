package app.rankzero.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.window.DialogProperties
import app.rankzero.core.designsystem.theme.RzColors

/**
 * A question over the screen in the "Obsidian" look (docs/design/ui-direction.md): a solid System
 * window (16dp corners, lit edge) with the app's own buttons, in place of Material's 28dp sheet.
 *
 * Material's dialog window still dims the screen and names the pane for screen readers; Back or a
 * tap beside the window calls [onDismiss]. The window keeps 24dp clear of the screen's edges by
 * itself (and is at most 560dp wide), so the screenshot test draws it as a phone does. The title,
 * text and [content] scroll when they don't fit (large text); the buttons stay in view.
 *
 * [dismissLabel] is the safe choice, outlined. [confirmLabel] is the main one: solid cyan, or a red
 * outline when [destructive] (it deletes, leaves or blocks). The two sit side by side, the safe one
 * first, when each label fits on one line in half the row; otherwise they stack, the main one on
 * top. Without [confirmLabel] the safe choice spans the row (the choices are in [content]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemDialog(
    onDismiss: () -> Unit,
    dismissLabel: String,
    title: String? = null,
    text: String? = null,
    confirmLabel: String? = null,
    onConfirm: () -> Unit = {},
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.keepClear(DialogMargin),
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        SystemWindow(Modifier.fillMaxWidth(), solid = true) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                title?.let { Text(it, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = RzColors.TextPrimary) }
                // Without a title the text is the question itself, so it reads as the main line.
                text?.let {
                    Text(
                        it,
                        style = if (title == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                        color = if (title == null) RzColors.TextPrimary else RzColors.TextMuted,
                    )
                }
                content()
            }
            DialogActions(
                Modifier.padding(top = 8.dp),
                safe = { DialogButton(dismissLabel, onDismiss, ActionTone.SECONDARY) },
                main = confirmLabel?.let { label ->
                    { DialogButton(label, onConfirm, if (destructive) ActionTone.DANGER else ActionTone.PRIMARY, enabled = confirmEnabled) }
                },
            )
        }
    }
}

/** Room left between a dialog and each edge of the screen. */
private val DialogMargin = 24.dp

/**
 * Measures the dialog [margin] clear of every edge of its window without counting the margin in
 * its own size: the window centres it, and a tap in the margin lands outside it (and dismisses).
 */
private fun Modifier.keepClear(margin: Dp): Modifier = layout { measurable, constraints ->
    val both = margin.roundToPx() * 2
    val placeable = measurable.measure(constraints.offset(horizontal = -both, vertical = -both))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** The safe choice and the main one: side by side at equal widths when both fit, else stacked. */
@Composable
private fun DialogActions(modifier: Modifier, safe: @Composable () -> Unit, main: (@Composable () -> Unit)?, gap: Dp = 12.dp) {
    Layout(contents = listOf(safe, main ?: {}), modifier = modifier) { (safeParts, mainParts), constraints ->
        val width = constraints.maxWidth
        val gapPx = gap.roundToPx()
        val first = safeParts.first()
        val second = mainParts.firstOrNull()
        if (second == null) {
            val only = first.measure(Constraints.fixedWidth(width))
            return@Layout layout(width, only.height) { only.placeRelative(0, 0) }
        }
        val half = (width - gapPx) / 2
        val sideBySide = first.maxIntrinsicWidth(Constraints.Infinity) <= half && second.maxIntrinsicWidth(Constraints.Infinity) <= half
        if (sideBySide) {
            val a = first.measure(Constraints.fixedWidth(half))
            val b = second.measure(Constraints.fixedWidth(half))
            val height = maxOf(a.height, b.height)
            layout(width, height) {
                a.placeRelative(0, (height - a.height) / 2)
                b.placeRelative(width - half, (height - b.height) / 2)
            }
        } else {
            val b = second.measure(Constraints.fixedWidth(width))
            val a = first.measure(Constraints.fixedWidth(width))
            layout(width, b.height + gapPx + a.height) {
                b.placeRelative(0, 0)
                a.placeRelative(0, b.height + gapPx)
            }
        }
    }
}
