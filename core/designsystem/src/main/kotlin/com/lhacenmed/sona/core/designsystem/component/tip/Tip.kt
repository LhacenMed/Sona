package com.lhacenmed.sona.core.designsystem.component.tip

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.lhacenmed.sona.core.designsystem.R
import com.lhacenmed.sona.core.designsystem.component.screen.LocalScreenCovered
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/**
 * Every tip the app shows - the one place a tip is defined: what it says, the gesture its glyph acts out, and how it is
 * shown. Their order is the order they are shown in where more than one is due; a tip's name is what is stored once it is
 * seen, so it is never renamed.
 *
 * Adding one is three steps, and nothing else changes - when it shows, how it waits, whether tips are on, its look and its
 * motion are the system's, the same for every tip:
 * 1. an entry here, its line in `strings.xml`;
 * 2. [tipAnchor] on its control, available while the control is on screen and can do what the tip tells;
 * 3. [rememberTipDone] called where the user does what it tells - which lets it go, or keeps it from ever showing.
 */
enum class Tip(@StringRes internal val text: Int, internal val glyph: TipGlyph, internal val style: TipStyle) {
    /** Quick play's long press, which opens what it plays from. */
    QUICK_PLAY_HOLD(R.string.tip_quick_play_hold, TipGlyph.HOLD, TipStyle.SPOTLIGHT),

    /** The mini player's swipe, which changes song - acted out by the player itself: see [tipAnchor]'s demo. */
    MINI_PLAYER_SWIPE(R.string.tip_mini_player_swipe, TipGlyph.SWIPE, TipStyle.POINTER),

    /** A library tab's long press in Library tabs, which opens the library on it. */
    LIBRARY_TAB_HOLD(R.string.tip_library_tab_hold, TipGlyph.HOLD, TipStyle.POINTER),
}

/** How a tip is shown on its control - see [TipLayer]. */
internal enum class TipStyle {
    /** The window dimmed but for its control, the one thing left to press - for a control the user must find. */
    SPOTLIGHT,

    /** Its card alone, pointing at its control, the window left as it is - for one the user already has in hand. */
    POINTER,
}

/** The gesture a tip's glyph acts out - see [TipLayer]'s `TipGlyph`. */
internal enum class TipGlyph { HOLD, SWIPE }

/** How still a control must have stood before its tip shows on it: the motion bringing it in, over. */
private const val ANCHOR_SETTLE_MILLIS = 700L

/** How long since the last touch before a tip shows: never in the middle of what the user is doing. */
private const val QUIET_MILLIS = 1_500L

/** Where a tip's control is, in the window, and what it acts out while its tip shows - see [tipAnchor]. */
internal class TipAnchor {
    var bounds by mutableStateOf(Rect.Zero)
    var movedAt = SystemClock.uptimeMillis()
    var demo: (suspend () -> Unit)? = null
}

/** A tip on screen; [ended] completes once the user does what it tells, or presses its Got it. */
internal class ShownTip(val tip: Tip) {
    val ended = CompletableDeferred<Unit>()
}

/**
 * The tips of one screen: which of their controls are on it - see [tipAnchor] - which tip shows, if one does, and when
 * the screen was last touched. Every window has its own - see [WindowTips] - which [TipLayer] draws and
 * [TipCoach] runs.
 */
@Stable
internal class TipGuide {
    internal val anchors = mutableStateMapOf<Tip, TipAnchor>()
    internal var shown by mutableStateOf<ShownTip?>(null)
    private var touchedAt = 0L

    /** Hears a tip done before it ever showed - see [TipCoach] - so it is never shown for what the user already knows. */
    internal var onDoneUnseen: ((Tip) -> Unit)? = null

    /** How many things over the window hold tips back now - see [HoldTips] - and when the last one let go. */
    internal var holds by mutableIntStateOf(0)
    private var releasedAt = 0L

    internal fun hold() {
        holds++
    }

    internal fun release() {
        holds--
        releasedAt = SystemClock.uptimeMillis()
    }

    /** A finger down anywhere in the window: the next tip waits for quiet. */
    internal fun onTouch() {
        touchedAt = SystemClock.uptimeMillis()
    }

    /** Lets the tip showing go: its Got it pressed. */
    internal fun dismiss() {
        shown?.ended?.complete(Unit)
    }

    /** The user did what [tip] tells: it goes if it shows, and is learned either way. */
    internal fun done(tip: Tip) {
        val showing = shown
        if (showing?.tip == tip) showing.ended.complete(Unit) else onDoneUnseen?.invoke(tip)
    }

    /** Returns once [tip]'s control has stood still, and the window gone untouched, long enough to show it. */
    internal suspend fun awaitQuiet(tip: Tip) {
        while (true) {
            val anchor = anchors[tip] ?: return
            val readyAt = maxOf(anchor.movedAt + ANCHOR_SETTLE_MILLIS, touchedAt + QUIET_MILLIS, releasedAt + QUIET_MILLIS)
            val now = SystemClock.uptimeMillis()
            if (now >= readyAt) return
            delay((readyAt - now).milliseconds)
        }
    }

    /**
     * Shows [tip] until the user does what it tells, or presses its Got it; then it counts as seen. Cancelled first - the
     * window losing focus, the control leaving - it is hidden and still due.
     */
    internal suspend fun show(tip: Tip) {
        val showing = ShownTip(tip)
        shown = showing
        try {
            showing.ended.await()
        } finally {
            if (shown === showing) shown = null
        }
    }
}

/**
 * Tells the window's tips the user did what [tip] tells - opened what a hold opens, skipped with a swipe: its tip goes if it
 * shows, and is never shown if it has not yet.
 */
@Composable
fun rememberTipDone(tip: Tip): () -> Unit {
    val guide = LocalTipGuide.current
    return remember(guide, tip) { { guide?.done(tip) } }
}

/**
 * Holds the window's tips back for as long as this is composed - for anything open over the screen within the window: a
 * FAB's menu, a busy scrim, a mode the user is in. Once the last lets go, the next tip waits a quiet moment more. Dialogs,
 * sheets and other windows need none of this: taking the window's focus holds tips already.
 */
@Composable
fun HoldTips() {
    val guide = LocalTipGuide.current ?: return
    if (LocalScreenCovered.current.value) return
    DisposableEffect(guide) {
        guide.hold()
        onDispose { guide.release() }
    }
}

/**
 * [content] - all a window's screens and the player over them - with the window's tips, told of every touch on it, so one
 * never shows in the middle of something; [coach] - a [TipCoach] - says when. Drawn over everything, so a tip can light any of
 * it. A screen covered by another neither shows a tip nor holds one back.
 */
@Composable
fun WindowTips(coach: @Composable () -> Unit, content: @Composable () -> Unit) {
    val guide = remember { TipGuide() }
    CompositionLocalProvider(LocalTipGuide provides guide) {
        Box(modifier = Modifier.tipTouches(guide), propagateMinConstraints = true) {
            content()
            TipLayer()
        }
        coach()
    }
}

/** The window's [TipGuide] - see [WindowTips]. */
internal val LocalTipGuide = staticCompositionLocalOf<TipGuide?> { null }

/** Tells [guide] of every finger put down in the window - read on its way in, taking nothing from what is beneath. */
internal fun Modifier.tipTouches(guide: TipGuide): Modifier = pointerInput(guide) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        guide.onTouch()
    }
}

/**
 * Marks this as [tip]'s control while it is [available] - on screen, at rest, and able to do what the tip tells - so the
 * tip may show on it: lit, or pointed at. While a nudge shows here, [demo] acts it out on the control itself; it is
 * cancelled the moment the tip goes, and must leave the control as it found it.
 */
fun Modifier.tipAnchor(tip: Tip, available: Boolean, demo: (suspend () -> Unit)? = null): Modifier = composed {
    val guide = LocalTipGuide.current ?: return@composed this
    if (!available || LocalScreenCovered.current.value) return@composed this
    val anchor = remember(guide, tip) { TipAnchor() }
    anchor.demo = demo
    DisposableEffect(guide, tip, anchor) {
        anchor.movedAt = SystemClock.uptimeMillis()
        guide.anchors[tip] = anchor
        onDispose { if (guide.anchors[tip] === anchor) guide.anchors.remove(tip) }
    }
    onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        if (bounds != anchor.bounds) {
            anchor.bounds = bounds
            anchor.movedAt = SystemClock.uptimeMillis()
        }
    }
}
