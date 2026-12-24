package com.lhacenmed.sona.feature.video

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.util.lerp
import com.lhacenmed.sona.core.navigation.stack.LayerBack
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** The floating video's area, as a share of the window's shorter side squared: that of a 16:9 one a little over half its width. */
private const val FLOATING_AREA = 0.18f

/** The most of the room it may float in that it takes of either side, until it is made larger. */
private const val FLOATING_MAX_SHARE = 0.7f

/** As large as it can be made: as its room is wide, and most of its height. */
private const val LARGEST_HEIGHT_SHARE = 0.8f

/**
 * Of the size it floats at first: made smaller than [MINI_FROM], it has no room for its controls and becomes [MINI_SHARE], out of
 * the way until it is pressed. Pulled back past [MINI_FROM] it is itself again; it turns a little under, not to flicker there.
 */
internal const val MINI_SHARE = 0.45f
internal const val MINI_FROM = 0.7f
private const val MINI_TURN = 0.95f

/** How much further it gives, pulled past its largest or its smallest: a quarter, as Android's pop-up does. */
private const val STRETCH = 0.25f

/** How much of it, past its room, would be out where it was thrown for it to be tucked away at a side, or closed at the foot. */
private const val TUCKED_FROM_SHARE = 0.3f
private const val CLOSED_FROM_SHARE = 0.5f

/** How large it is as it leaves, or before it has come. */
private const val LEFT_SCALE = 0.85f

/** How the player is drawn: what of it, [clip], how that is scaled and moved to stand in the window, its [corner] there, and how faded. */
internal class Placed(val clip: Rect, val scale: Float, val offset: Offset, val corner: Float, val alpha: Float)

/**
 * Where the video stands in its window, and everywhere on the way: full, or small over a corner, from one to the other, in and
 * out. The player is always laid out whole, as large as the window, and only drawn smaller - so the picture's surface is never
 * resized on the way, and nothing is laid out or composed for a frame of it. All of it is read where the player is drawn.
 *
 * Floating, it belongs to a corner: whatever moves or resizes it, it is drawn from there, so it grows out of its corner and
 * stays in it as its picture, its room or the window change.
 */
@Stable
internal class VideoPlacement {
    /** From floating, 0, to full, 1. */
    val expansion = Animatable(1f)

    /** From gone, 0, to there, 1. */
    val presence = Animatable(0f)

    /** A back gesture on the full player: it shrinks where it is, and the screens come forward under it - floating, it leaves them be. */
    val back = LayerBack(left = { 1 - presence.value * expansion.value })

    /** Which corner it floats at: at the start and the bottom at first, opposite the screens' own buttons. */
    var isAtEnd by mutableStateOf(false)
        private set
    var isAtBottom by mutableStateOf(true)
        private set

    /** How large it is, against the size it floats at first; and how large it was last made, which it opens back to from [isMini]. */
    private val enlargement = Animatable(1f)
    private var chosen = 1f

    /** While it is held to be resized: how large the fingers ask for, however far it goes. */
    private var asked by mutableStateOf<Float?>(null)

    /** Whether it is mini, or would be, let go now: the picture alone, with no controls, opened back up by a press. */
    var isMini by mutableStateOf(false)
        private set

    /** Whether it is tucked away at its side, all but [tuckedStrip] of it past the window's edge. */
    var isTucked by mutableStateOf(false)
    var tuckedStrip by mutableFloatStateOf(0f)

    /** The last frame of the picture, shown in its place as it leaves: the picture itself, on a layer of its own, cannot fade. */
    var lastFrame by mutableStateOf<ImageBitmap?>(null)
    var captureFrame: suspend (Size) -> ImageBitmap? = { null }

    /** How far it is from its corner: under a finger, or on its way there. */
    private val away = Animatable(Offset.Zero, Offset.VectorConverter)

    /** The window, the room of it to float in, and where the picture lies in the full player. */
    var window by mutableStateOf(Size.Zero)
    var room by mutableStateOf({ Rect(Offset.Zero, window) })
    var picture by mutableStateOf({ Rect(Offset.Zero, window) })

    /** The room starts at the right in a right-to-left language. */
    var isRtl by mutableStateOf(false)
    private val isAtRight: Boolean get() = isAtEnd != isRtl

    /** Whether it stands full and still, over the whole window. */
    val isFull: Boolean get() = presence.value == 1f && expansion.value == 1f && back.isAtRest

    /** Whether it floats, nothing of it on the way to or from being full. */
    val isFloatingStill: Boolean get() = presence.value > 0f && expansion.value == 0f

    /** How much of it is there, floating: it fades in and out, growing and shrinking a little. */
    val floatingAlpha: Float get() = presence.value.coerceIn(0f, 1f)
    val floatingGrowth: Float get() = lerp(LEFT_SCALE, 1f, floatingAlpha)

    /** Where a picture of [ratio] lies in the window, fitted to it. */
    fun fitted(ratio: Float): Rect {
        val size = if (window.width / window.height > ratio) Size(window.height * ratio, window.height) else Size(window.width, window.width / ratio)
        return Rect(Offset((window.width - size.width) / 2, (window.height - size.height) / 2), size)
    }

    /** Where the floating video stands now, in the window. */
    fun floating(): Rect {
        val size = floatingSize()
        return Rect(cornerOffset(size, room(), isAtEnd, isAtBottom) + away.value, size)
    }

    private fun ratio(): Float? = picture().takeIf { it.width > 0f && it.height > 0f }?.let { it.width / it.height }

    /** How wide a picture of [ratio] floats at first. */
    private fun firstWidth(ratio: Float): Float {
        val area = FLOATING_AREA * min(window.width, window.height).let { it * it }
        val room = room()
        return minOf(sqrt(area * ratio), room.width * FLOATING_MAX_SHARE, room.height * FLOATING_MAX_SHARE * ratio).coerceAtLeast(0f)
    }

    private fun floatingSize(): Size {
        val ratio = ratio() ?: return Size.Zero
        val first = firstWidth(ratio)
        // The room smaller than it was, as the window turns, it is never larger than that - but for a pull past it, and on its way back.
        val isMoving = asked != null || enlargement.isRunning
        val width = first * if (isMoving) enlargement.value else enlargement.value.coerceAtMost(largest(first, ratio))
        return Size(width, width / ratio)
    }

    /** As large as it can be made, of the size it floats at first. */
    private fun largest(first: Float, ratio: Float): Float {
        val room = room()
        return if (first <= 0f) 1f else (minOf(room.width, room.height * LARGEST_HEIGHT_SHARE * ratio) / first).coerceAtLeast(1f)
    }

    private fun cornerOffset(size: Size, room: Rect, atEnd: Boolean, atBottom: Boolean) = Offset(
        x = when {
            isTucked -> if (atEnd != isRtl) window.width - tuckedStrip else tuckedStrip - size.width
            atEnd != isRtl -> room.right - size.width
            else -> room.left
        },
        y = if (atBottom) room.bottom - size.height else room.top,
    )

    /** How the player is drawn this frame, its corner [floatingCorner] while it floats and the window's own while it is full. */
    fun placed(density: Density, floatingCorner: Float): Placed {
        val full = Rect(Offset.Zero, window)
        val expansion = expansion.value.coerceIn(0f, 1f)
        val clip = lerp(picture(), full, expansion)
        // In and out, the full player rises from the window's foot, and the floating one fades where it stands.
        val grown = lerp(floatingGrowth, 1f, expansion)
        val pulled = with(back) { density.layer(window.width, window.height) }
        val at = lerp(floating(), full, expansion)
            .scaled(grown * pulled.scale)
            .translate(pulled.x, pulled.y + (1 - presence.value) * window.height * expansion)
        return Placed(clip, scale = if (clip.width > 0f) at.width / clip.width else 1f, offset = at.topLeft, corner = lerp(floatingCorner, back.corner, expansion), alpha = lerp(floatingAlpha, 1f, expansion))
    }

    private fun Rect.scaled(scale: Float): Rect {
        val size = Size(width * scale, height * scale)
        return Rect(Offset(center.x - size.width / 2, center.y - size.height / 2), size)
    }

    /** Where it is touched: itself, and [reach] past the sides it is pulled by - or, a strip at the window's edge, as wide as a finger. */
    fun touched(reach: Float, finger: Float): Rect {
        val at = floating()
        val out = when {
            isTucked -> Offset((finger - tuckedStrip).coerceAtLeast(0f), 0f)
            isMini -> Offset.Zero
            else -> Offset(reach, reach)
        }
        return Rect(
            left = if (isAtRight) at.left - out.x else at.left,
            top = if (isAtBottom) at.top - out.y else at.top,
            right = if (isAtRight) at.right else at.right + out.x,
            bottom = if (isAtBottom) at.bottom else at.bottom + out.y,
        )
    }

    /** Which of its sides a finger at [position] in the window pulls, within [reach] of it: only those away from its corner, -1 or 1. */
    fun pulledSides(position: Offset, reach: Float): Offset {
        if (isTucked || isMini) return Offset.Zero
        val at = floating()
        return Offset(
            x = if (isAtRight && position.x < at.left + reach) -1f else if (!isAtRight && position.x > at.right - reach) 1f else 0f,
            y = if (isAtBottom && position.y < at.top + reach) -1f else if (!isAtBottom && position.y > at.bottom - reach) 1f else 0f,
        )
    }

    suspend fun drag(by: Offset) = away.snapTo(away.value + by)

    /**
     * Held to be resized, from its corner - or, [isMoved] by a finger before the second, the one it is nearest to now. Tucked away,
     * it is not.
     */
    suspend fun beginResize(isMoved: Boolean = false) {
        if (isTucked) return
        val from = floating()
        asked = enlargement.value
        if (isMoved) standAt(from, atEnd = (from.center.x > room().center.x) != isRtl, atBottom = from.center.y > room().center.y)
    }

    /** Makes it [by] times as large, its corner staying where it is. Returns whether it turned mini, or back. */
    suspend fun resize(by: Float): Boolean {
        val ratio = ratio() ?: return false
        val largest = largest(firstWidth(ratio), ratio)
        val asks = ((asked ?: return false) * by).coerceIn(MINI_SHARE / 2, largest * 1.5f)
        asked = asks
        enlargement.snapTo(
            when {
                asks > largest -> largest + (asks - largest) * STRETCH
                asks < MINI_SHARE -> MINI_SHARE - (MINI_SHARE - asks) * STRETCH
                else -> asks
            },
        )
        val wasMini = isMini
        isMini = asks < if (wasMini) MINI_FROM else MINI_FROM * MINI_TURN
        return isMini != wasMini
    }

    /** Let go of: mini, it goes down to that, to open back up as large as it was before; else it stays as large as it was made. */
    suspend fun endResize() {
        if (asked == null) return
        asked = null
        val ratio = ratio() ?: return
        if (!isMini) chosen = enlargement.value.coerceIn(MINI_FROM, largest(firstWidth(ratio), ratio))
        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { enlargement.animateTo(if (isMini) MINI_SHARE else chosen, FloatingSpring) }
            launch { away.animateTo(Offset.Zero, FloatingOffsetSpring) }
        }
    }

    /** Pressed: back from being tucked away, or from mini to as large as it was before. */
    suspend fun open() {
        if (isTucked) {
            val from = floating()
            isTucked = false
            standAt(from, isAtEnd, isAtBottom)
            away.animateTo(Offset.Zero, FloatingOffsetSpring)
        } else if (isMini) {
            isMini = false
            enlargement.animateTo(chosen, FloatingSpring)
        }
    }

    /** In its corner, for a video just opened: not where the last one was let go of. */
    suspend fun stand() {
        lastFrame = null
        away.snapTo(Offset.Zero)
    }

    /** On to its corner from [from], where it was in another room: the app's own, or the whole display's. */
    suspend fun glideFrom(from: Rect) {
        standAt(from, isAtEnd, isAtBottom)
        away.animateTo(Offset.Zero, FloatingOffsetSpring)
    }

    /** Thrown out at the foot, moving at [velocity]: it goes on down as it fades. */
    suspend fun fall(velocity: Velocity) {
        away.animateTo(away.value + Offset(0f, floating().height), FloatingOffsetSpring, Offset(velocity.x, velocity.y))
    }

    /** Belongs to that corner from now on, without moving [from] where it is. */
    private suspend fun standAt(from: Rect, atEnd: Boolean, atBottom: Boolean) {
        isAtEnd = atEnd
        isAtBottom = atBottom
        away.snapTo(from.topLeft - cornerOffset(from.size, room(), atEnd, atBottom))
    }

    /** Whether, let go moving at [velocity], it was thrown out at the window's foot: the way to close it. */
    fun isThrownOut(velocity: Velocity): Boolean {
        val from = floating()
        val foot = room().bottom
        return from.bottom > foot && from.bottom + velocity.y * THROW_SECONDS > foot + from.height * CLOSED_FROM_SHARE
    }

    /** Let go moving at [velocity]: it goes on to the corner it was thrown toward - or, let go past a side, is tucked away there. */
    suspend fun settle(velocity: Velocity) {
        val from = floating()
        val room = room()
        val thrownTo = from.center + Offset(velocity.x, velocity.y) * THROW_SECONDS
        // Out past the side already: thrown across the room, it goes to the corner there instead.
        val out = from.width * TUCKED_FROM_SHARE
        val thrownBy = velocity.x * THROW_SECONDS
        isTucked = (from.right > room.right && from.right + thrownBy > room.right + out) || (from.left < room.left && from.left + thrownBy < room.left - out)
        standAt(from, atEnd = (thrownTo.x > room.center.x) != isRtl, atBottom = thrownTo.y > room.center.y)
        away.animateTo(Offset.Zero, FloatingOffsetSpring, Offset(velocity.x, velocity.y))
    }

    private companion object {
        /** How far ahead a throw is looked: where it would be a fifth of a second on. */
        const val THROW_SECONDS = 0.2f

        /** How it goes where it is let go toward, and to the size it is let go at: quick, and settling with the least give. */
        val FloatingSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 500f)
        val FloatingOffsetSpring = spring(dampingRatio = 0.82f, stiffness = 500f, visibilityThreshold = Offset.VisibilityThreshold)
    }
}
