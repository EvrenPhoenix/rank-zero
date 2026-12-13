package app.rankzero.core.designsystem.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement

/**
 * A tap anywhere on this element, for touch only: skip a System line that is still typing, close
 * a notice by tapping beside it, or (with an empty [onTap]) stop taps from falling through.
 *
 * Screen readers don't see it. As a `clickable`, a tap-anywhere area becomes one big button that
 * swallows every line of text on it; the screens that use this always offer their own buttons and
 * Back. A tap that a button inside already handled doesn't reach it.
 */
fun Modifier.tapAnywhere(onTap: () -> Unit): Modifier = this then TapAnywhereElement(onTap)

private class TapAnywhereElement(private val onTap: () -> Unit) : ModifierNodeElement<TapAnywhereNode>() {
    override fun create() = TapAnywhereNode(onTap)

    override fun update(node: TapAnywhereNode) {
        node.onTap = onTap
    }

    override fun equals(other: Any?) = other is TapAnywhereElement && other.onTap === onTap

    override fun hashCode() = onTap.hashCode()
}

private class TapAnywhereNode(var onTap: () -> Unit) : DelegatingNode() {
    init {
        // Reads [onTap] at tap time, so a new lambda never restarts the gesture.
        delegate(SuspendingPointerInputModifierNode { detectTapGestures { onTap() } })
    }
}
