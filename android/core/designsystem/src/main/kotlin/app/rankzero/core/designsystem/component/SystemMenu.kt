package app.rankzero.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

/**
 * A short list of choices that opens from a control (a held message, an options button), in the
 * "Obsidian" look (docs/design/ui-direction.md): a raised matte panel, a shade lighter than the
 * panels it covers, with a crisp edge lit along the top and 12dp corners, no shadow and no tint, in
 * place of Material's sheet.
 *
 * Material's menu still does the rest: it opens beside its anchor (above it when there's no room
 * below), closes on Back or a tap outside ([onDismiss]) and takes a screen reader's focus. Put it
 * in the same Box as its anchor, and fill it with [SystemMenuItem]s.
 */
@Composable
fun SystemMenu(expanded: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = modifier,
        shape = MenuShape,
        containerColor = RzColors.PanelHigh,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = MenuBorder,
        content = content,
    )
}

/**
 * One choice in a [SystemMenu]: a row at least 48dp tall, in the same type as a Settings row.
 * [danger] colours it red for a choice that removes someone or ends something.
 */
@Composable
fun SystemMenuItem(text: String, onClick: () -> Unit, danger: Boolean = false) {
    Box(
        Modifier
            .fillMaxWidth()
            .sizeIn(minWidth = MenuMinWidth, maxWidth = MenuMaxWidth, minHeight = 48.dp)
            .clickable(indication = if (danger) DangerRipple else LocalIndication.current, interactionSource = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = if (danger) RzColors.Danger else RzColors.TextPrimary)
    }
}

private val MenuShape = RoundedCornerShape(12.dp)
private val MenuBorder = BorderStroke(1.dp, RaisedEdge)
private val MenuMinWidth = 168.dp
private val MenuMaxWidth = 280.dp
private val DangerRipple = ripple(color = RzColors.Danger)
