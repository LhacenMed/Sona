package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.PopupPositionProvider
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long a tooltip stays once the finger that asked for it lifts, as Material's does. */
private const val TOOLTIP_LINGER_MILLIS = 1_500L

/** The gap Material leaves between a tooltip and its button. */
private val TooltipSpacing = 4.dp

/** The least room between a tooltip and the window's sides. */
private val TooltipMargin = 8.dp

private class ShownTooltip(val label: String, val button: IntRect)

/** The one tooltip a window shows at a time - see [ProvideTooltips]. */
@OptIn(ExperimentalMaterial3Api::class)
@Stable
private class Tooltips(private val scope: CoroutineScope) {
    val state = TooltipState(isPersistent = true)
    var shown by mutableStateOf<ShownTooltip?>(null)
        private set
    private var job: Job? = null

    fun show(tooltip: ShownTooltip) {
        shown = tooltip
        job?.cancel()
        job = scope.launch { state.show(MutatePriority.PreventUserInput) }
    }

    fun letGo(tooltip: ShownTooltip, afterMillis: Long) {
        if (shown !== tooltip) return
        job?.cancel()
        job = scope.launch {
            delay(afterMillis.milliseconds)
            state.dismiss()
        }
    }
}

private val LocalTooltips = staticCompositionLocalOf<Tooltips?> { null }

/**
 * Shows the tooltips of the buttons in [content] - see [Modifier.tooltip] - as Material's plain tooltip, in the theme around
 * it. Each window has its own, as a tooltip shown from another would lie under it: the theme, the dialogs and the sheets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProvideTooltips(content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val tooltips = remember { Tooltips(scope) }
    CompositionLocalProvider(LocalTooltips provides tooltips, content = content)
    val shown = tooltips.shown ?: return
    val above = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above, TooltipSpacing)
    val below = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below, TooltipSpacing)
    val density = LocalDensity.current
    val barHeight = WindowInsets.statusBars.union(WindowInsets.displayCutout).getTop(density)
    TooltipBox(
        positionProvider = remember(shown, above, below, barHeight) {
            object : PopupPositionProvider {
                override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                    // Above its button, clear of the finger; under one at the window's top, where it would cover the status bar.
                    val top = shown.button.top - popupContentSize.height - with(density) { TooltipSpacing.roundToPx() }
                    val at = (if (top < barHeight) below else above).calculatePosition(shown.button, windowSize, layoutDirection, popupContentSize)
                    // Material's may touch the window's side; this stands off it.
                    val margin = with(density) { TooltipMargin.roundToPx() }
                    return at.copy(x = at.x.coerceIn(margin, maxOf(margin, windowSize.width - popupContentSize.width - margin)))
                }
            }
        },
        tooltip = { PlainTooltip { Text(shown.label) } },
        state = tooltips.state,
        enableUserInput = false,
    ) {}
}

/**
 * Has a button that shows only an icon say its name, [label], in a tooltip while it is held - felt, and never also a tap - or
 * pointed at with a mouse. Null for a button with nothing to say, or whose hold does something of its own. A screen reader
 * reads the icon's own description, so nothing more is told to it.
 */
fun Modifier.tooltip(label: String?): Modifier = if (label == null) this else this then TooltipElement(label)

private data class TooltipElement(val label: String) : ModifierNodeElement<TooltipNode>() {
    override fun create() = TooltipNode(label)

    override fun update(node: TooltipNode) {
        node.label = label
    }
}

private class TooltipNode(var label: String) : DelegatingNode(), LayoutAwareModifierNode, CompositionLocalConsumerModifierNode {
    private var coordinates: LayoutCoordinates? = null
    private var shown: ShownTooltip? = null

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    // On the initial pass, ahead of the button beneath - see [longPress].
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (down.type == PointerType.Mouse || awaitPressEnd(down, PointerEventPass.Initial, holds = true) != PressEnd.Held) return@awaitEachGesture
                    currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.LongPress)
                    show()
                    try {
                        consumeUntilLifted(PointerEventPass.Initial)
                    } finally {
                        letGo(TOOLTIP_LINGER_MILLIS)
                    }
                }
            },
        )
        delegate(
            SuspendingPointerInputModifierNode {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.first().type != PointerType.Mouse) continue
                        if (event.type == PointerEventType.Enter) show() else if (event.type == PointerEventType.Exit) letGo(0)
                    }
                }
            },
        )
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
    }

    override fun onDetach() {
        letGo(0)
        coordinates = null
    }

    private fun show() {
        val at = coordinates?.takeIf { it.isAttached } ?: return
        val tooltip = ShownTooltip(label, IntRect(at.positionInWindow().round(), at.size))
        shown = tooltip
        currentValueOf(LocalTooltips)?.show(tooltip)
    }

    private fun letGo(afterMillis: Long) {
        val tooltip = shown ?: return
        shown = null
        currentValueOf(LocalTooltips)?.letGo(tooltip, afterMillis)
    }
}
