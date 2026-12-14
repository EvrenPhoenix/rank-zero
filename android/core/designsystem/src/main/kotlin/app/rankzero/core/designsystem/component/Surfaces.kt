package app.rankzero.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.dp
import app.rankzero.core.designsystem.theme.RzColors

/*
 * Surfaces in the "Obsidian" look (docs/design/ui-direction.md): matte, nearly opaque panels with
 * a crisp 1dp edge that catches a little light along the top; one accent, used sparingly. All
 * plain fills and borders with brushes built once, so every Android version draws them the same,
 * cheaply, and the screenshot tests see exactly what phones show.
 */

/** Matte panel fill: nearly opaque, so a hint of the background's depth comes through. */
private val PanelFill = Brush.verticalGradient(listOf(RzColors.Panel.copy(alpha = 0.94f), RzColors.Abyss.copy(alpha = 0.94f)))

/** The edge: a faint light along the top, then a quiet line. */
private val Edge = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.12f), 0.3f to RzColors.Line, 1f to RzColors.Line)

/**
 * The edge of a raised surface ([RzColors.PanelHigh], a menu over panels): the same light along the
 * top, then a line a step brighter than a panel's, so it stays crisp against the lighter fill.
 */
internal val RaisedEdge = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f), 0.3f to RzColors.Hairline, 1f to RzColors.Hairline)

/** The emphasised edge: lit in the accent from the top left, settling into the quiet line. */
private val EdgeLit = Brush.linearGradient(0f to RzColors.Cyan.copy(alpha = 0.7f), 0.4f to RzColors.Cyan.copy(alpha = 0.18f), 0.75f to RzColors.Line, 1f to RzColors.Line)

private val EmphasisGlow = Shadow(radius = 24.dp, color = RzColors.Cyan, alpha = 0.09f)

/**
 * A panel: a matte surface with a crisp edge. [emphasis] lights the edge in the accent from the
 * top left and adds the screen's one soft glow, for the panel that matters most on a screen.
 */
fun Modifier.panel(shape: Shape, emphasis: Boolean = false): Modifier =
    then(if (emphasis) Modifier.dropShadow(shape, EmphasisGlow) else Modifier)
        .background(PanelFill, shape)
        .border(1.dp, if (emphasis) EdgeLit else Edge, shape)

/** A quiet 1dp outline (secondary buttons, unselected chips, steppers). */
fun Modifier.outline(shape: Shape, color: Color = RzColors.Hairline): Modifier = border(1.dp, color, shape)

/** Selected: a faint wash of [color] (the accent by default) inside a crisp edge of it. */
fun Modifier.selectedFill(shape: Shape, color: Color = RzColors.Cyan): Modifier =
    background(color.copy(alpha = 0.1f), shape).border(1.dp, color.copy(alpha = 0.5f), shape)

private val PrimaryFillBrush = Brush.verticalGradient(listOf(RzColors.ButtonStart, RzColors.ButtonEnd))
private val PrimaryEdge = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0f)))
private val PrimaryGlow = Shadow(radius = 16.dp, color = RzColors.Cyan, alpha = 0.2f)

/**
 * The primary action's fill: solid accent (a touch lighter at the top), a fine light edge along
 * its top, dark ([RzColors.OnAccent]) text or icons. [glow] adds a soft accent glow beneath.
 */
fun Modifier.primaryFill(shape: Shape, glow: Boolean = true): Modifier =
    then(if (glow) Modifier.dropShadow(shape, PrimaryGlow) else Modifier)
        .background(PrimaryFillBrush, shape)
        .border(1.dp, PrimaryEdge, shape)
