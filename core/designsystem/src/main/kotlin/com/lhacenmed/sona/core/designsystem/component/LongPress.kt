package com.lhacenmed.sona.core.designsystem.component

import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.ripple
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import kotlinx.coroutines.CancellationException

/** How a press held on something ended: lifted as a tap, held long enough, or let go of - moved off, or taken by a scroll. */
internal sealed interface PressEnd {
    class Released(val up: PointerInputChange) : PressEnd
    data object Held : PressEnd
    data object Abandoned : PressEnd
}

/**
 * Follows the press begun by [down] - on [pass] - to its end: [PressEnd.Held] once held still for the long-press timeout,
 * where [holds]. Moving beyond the touch slop, leaving the bounds, or anything else taking the pointer - a list beginning
 * to scroll - abandons it, as the platform's own buttons do, so neither a tap nor a long press comes of a press moved away.
 */
internal suspend fun AwaitPointerEventScope.awaitPressEnd(down: PointerInputChange, pass: PointerEventPass, holds: Boolean): PressEnd {
    suspend fun AwaitPointerEventScope.follow(): PressEnd {
        while (true) {
            val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: return PressEnd.Abandoned
            if (change.changedToUpIgnoreConsumed()) return if (change.isConsumed) PressEnd.Abandoned else PressEnd.Released(change)
            val moved = (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            if (moved || change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding)) return PressEnd.Abandoned
        }
    }
    if (!holds) return follow()
    return withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { follow() } ?: PressEnd.Held
}

/** Takes every change of the press under way until its last finger lifts - the rest of a long press, so it is never also a tap. */
internal suspend fun AwaitPointerEventScope.consumeUntilLifted(pass: PointerEventPass) {
    do {
        val event = awaitPointerEvent(pass)
        event.changes.forEach { it.consume() }
    } while (event.changes.any { it.pressed })
}

/**
 * Calls [onLongPress] once a press has been held still for the platform's long-press timeout, then keeps the rest of that
 * press - its lifting included - from whatever sits beneath, so it is never also a tap: for a button whose long press is
 * an action of its own. A press moved away is no long press. Every press is reported to [interactionSource], where one
 * is given, long or not.
 *
 * Read on the initial pass, before the button beneath sees the press at all. A new [onLongPress] - a screen recomposed by
 * what the long press opened - is taken up in place, never restarting the press under way: restarted, it would let that
 * press's lifting through to the button as a tap.
 */
fun Modifier.longPress(onLongPress: () -> Unit, interactionSource: MutableInteractionSource? = null): Modifier =
    this then LongPressElement(onLongPress, interactionSource)

private data class LongPressElement(
    val onLongPress: () -> Unit,
    val interactionSource: MutableInteractionSource?,
) : ModifierNodeElement<LongPressNode>() {
    override fun create() = LongPressNode(onLongPress, interactionSource)

    override fun update(node: LongPressNode) {
        node.onLongPress = onLongPress
        node.interactionSource = interactionSource
    }
}

private class LongPressNode(
    var onLongPress: () -> Unit,
    var interactionSource: MutableInteractionSource?,
) : DelegatingNode() {
    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // The source as the press began, so its press and its release are told to the same one.
                    val source = interactionSource
                    val press = PressInteraction.Press(down.position)
                    source?.tryEmit(press)
                    try {
                        if (awaitPressEnd(down, PointerEventPass.Initial, holds = true) == PressEnd.Held) {
                            onLongPress()
                            consumeUntilLifted(PointerEventPass.Initial)
                        }
                    } finally {
                        source?.tryEmit(PressInteraction.Release(press))
                    }
                }
            },
        )
    }
}

/**
 * Something tapped for [onClick] and, with [onLongClick], held for something more, which [onLongClickLabel] names to a
 * screen reader - the app's one tap-and-hold, in place of `combinedClickable`.
 *
 * It behaves as the platform's buttons do: the press shows at once, a tap is taken as the finger lifts, and a press held
 * still for the long-press timeout is a long press - felt, where [hapticOnLongClick], and never also a tap. A press moved
 * beyond the touch slop, or taken by a list as it scrolls, is let go of: its ripple fades and nothing comes of it.
 * Focused, Enter taps it. Shown by [indication] - the theme's ripple, unless told otherwise - and its presses told to
 * [interactionSource], where one is given to follow them.
 */
fun Modifier.pressable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    role: Role? = null,
    enabled: Boolean = true,
    hapticOnLongClick: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    indication: Indication? = ripple(),
): Modifier = this
    .focusable(enabled, interactionSource)
    .then(PressableElement(interactionSource, indication, onClick, onLongClick, onLongClickLabel, role, enabled, hapticOnLongClick))

private data class PressableElement(
    val interactionSource: MutableInteractionSource?,
    val indication: Indication?,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
    val onLongClickLabel: String?,
    val role: Role?,
    val enabled: Boolean,
    val hapticOnLongClick: Boolean,
) : ModifierNodeElement<PressableNode>() {
    override fun create() = PressableNode(interactionSource, indication, onClick, onLongClick, onLongClickLabel, role, enabled, hapticOnLongClick)

    override fun update(node: PressableNode) {
        node.updateIndication(interactionSource, indication)
        node.onClick = onClick
        node.onLongClick = onLongClick
        node.onLongClickLabel = onLongClickLabel
        node.role = role
        node.enabled = enabled
        node.hapticOnLongClick = hapticOnLongClick
        node.invalidateSemantics()
    }
}

private class PressableNode(
    private var givenSource: MutableInteractionSource?,
    private var indication: Indication?,
    var onClick: () -> Unit,
    var onLongClick: (() -> Unit)?,
    var onLongClickLabel: String?,
    var role: Role?,
    var enabled: Boolean,
    var hapticOnLongClick: Boolean,
) : DelegatingNode(), SemanticsModifierNode, KeyInputModifierNode, CompositionLocalConsumerModifierNode {

    override val shouldMergeDescendantSemantics: Boolean get() = true

    /** Where presses are told: the one given, or one of its own for its ripple to follow. */
    private var interactionSource: MutableInteractionSource = givenSource ?: MutableInteractionSource()
    private var indicationNode: DelegatableNode? = null

    init {
        delegate(
            SuspendingPointerInputModifierNode {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (!enabled) return@awaitEachGesture
                    down.consume()
                    // As the press began: what it held then is what its end is told to, and what it does.
                    val source = interactionSource
                    val longClick = onLongClick
                    val press = PressInteraction.Press(down.position)
                    source.tryEmit(press)
                    var end: PressInteraction = PressInteraction.Cancel(press)
                    try {
                        when (val pressEnd = awaitPressEnd(down, PointerEventPass.Main, holds = longClick != null)) {
                            is PressEnd.Released -> {
                                pressEnd.up.consume()
                                end = PressInteraction.Release(press)
                                onClick()
                            }
                            PressEnd.Held -> {
                                end = PressInteraction.Release(press)
                                if (hapticOnLongClick) currentValueOf(LocalHapticFeedback).performHapticFeedback(HapticFeedbackType.LongPress)
                                longClick?.invoke()
                                consumeUntilLifted(PointerEventPass.Main)
                            }
                            PressEnd.Abandoned -> Unit
                        }
                    } catch (cancelled: CancellationException) {
                        end = PressInteraction.Cancel(press)
                        throw cancelled
                    } finally {
                        source.tryEmit(end)
                    }
                }
            },
        )
        indicationNode = (indication as? IndicationNodeFactory)?.let { delegate(it.create(interactionSource)) }
    }

    fun updateIndication(source: MutableInteractionSource?, indication: Indication?) {
        if (source == givenSource && indication == this.indication) return
        givenSource = source
        this.indication = indication
        interactionSource = source ?: MutableInteractionSource()
        indicationNode?.let(::undelegate)
        indicationNode = (indication as? IndicationNodeFactory)?.let { delegate(it.create(interactionSource)) }
    }

    override fun SemanticsPropertyReceiver.applySemantics() {
        val node = this@PressableNode
        node.role?.let { role = it }
        onClick { node.onClick(); true }
        node.onLongClick?.let { longClick -> onLongClick(node.onLongClickLabel) { longClick(); true } }
        if (!node.enabled) disabled()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val isActivation = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.DirectionCenter || event.key == Key.Spacebar
        if (!enabled || !isActivation) return false
        if (event.type == KeyEventType.KeyUp) onClick()
        return true
    }

    override fun onPreKeyEvent(event: KeyEvent): Boolean = false
}
