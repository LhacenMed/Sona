package com.lhacenmed.sona.core.navigation.stack

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.NavigationEventState
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How far a back gesture is, eased as Android eases it ([q], 0 to 1), how far up or down the finger went, and from which edge. */
internal class Pose(val q: Float, val dy: Float, val edge: Int)

/** How a screen, or what lies over them, is drawn this frame. [shaped]: with the window's corners. */
class Paint internal constructor(
    val scale: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val alpha: Float = 1f,
    val scrim: Float = 0f,
    val shaped: Boolean = false,
)

internal val Still = Paint()

/** Which way what is gone back from came in, and so how it and what lies below it move as it is pulled. */
internal enum class BackMotion {
    /** From the side, as a screen does: pulled toward it, the one below drifting in from the other. */
    SLIDE,

    /** From the foot, as the full video does: it shrinks where it is, the screens [setBack] behind it, neither moving aside. */
    DROP,
}

/**
 * A back gesture on what is on top of the window, a screen or a layer over them all, from the finger down until it is let go of
 * - and how what it pulls, and what lies below that, are drawn for it. The one there is, so everything gone back from moves
 * alike, each by its [motion]. Fed by [BackGestureHandler].
 */
internal class BackGesture(private val motion: BackMotion) {
    var state: NavigationEventState<*>? = null

    /** The window's own corner, which what is pulled has from the moment it is, as Android's preview does. */
    var corner = 0f

    /** Which way the app reads: a screen comes in from its end and leaves to it - the right, or the left in a right-to-left language. */
    var isRtl = false
    val towardEnd get() = if (isRtl) -1 else 1

    /** The first event of the gesture held now; null when none is. */
    private var start by mutableStateOf<NavigationEvent?>(null)
    private var last: NavigationEvent? = null

    /** A gesture let go short of going back, growing back as [returning] runs from 1 to 0. */
    private var cancelled by mutableStateOf<Pose?>(null)
    private val returning = Animatable(1f)

    /** Whether a back gesture is held now. */
    val isHeld: Boolean get() = start != null

    val isActive: Boolean get() = isHeld || cancelled != null

    /** How far it pulls now, held or growing back; null while nothing is pulled. */
    val pose: Pose? get() = holding ?: cancelled?.let { Pose(it.q * returning.value, it.dy * returning.value, it.edge) }

    suspend fun hold(event: NavigationEvent) {
        if (start == null) {
            // A new gesture ends what the last one was still drawing.
            cancelled = null
            returning.snapTo(1f)
            start = event
        }
        last = event
    }

    private fun pose(event: NavigationEvent, first: NavigationEvent) =
        Pose(BackGestureEasing.transform(event.progress), event.touchY - first.touchY, first.swipeEdge)

    /** The gesture held now, read where the screen is drawn so it moves in the frame the finger does. */
    private val holding: Pose?
        get() {
            val first = start ?: return null
            // Android can report idle before the completion callback takes ownership of the last pose.
            val event = (state?.transitionState as? NavigationEventTransitionState.InProgress)?.latestEvent ?: last ?: return null
            return pose(event, first)
        }

    /** Let go short of going back: grows back in a quarter second, eased in and out. */
    fun cancel(scope: CoroutineScope) {
        val first = start ?: return
        val pose = last?.let { pose(it, first) }
        start = null
        if (pose == null) return
        cancelled = pose
        scope.launch {
            returning.snapTo(1f)
            returning.animateTo(0f, tween(CANCEL_MILLIS, easing = FastOutSlowInEasing))
            if (cancelled === pose) cancelled = null
        }
    }

    /** Let go to go back: how far it had pulled, for the way out to go on from; null for a back with no gesture. */
    fun letGo(): Pose? {
        val first = start ?: return null
        start = null
        return last?.let { pose(it, first) }
    }

    // As the finger goes up or down, up to half the window, eased; never nearer than 8dp to the window's edge.
    private fun Density.lift(height: Float, scale: Float, dy: Float): Float {
        val half = height / 2
        val most = max(0f, height * (1 - scale) / 2 - 8.dp.toPx())
        return sign(dy) * most * DecelerateEasing.transform(min(abs(dy), half) / half)
    }

    /** What is pulled, shrunk: to the middle - or, sliding, pulled from the start's edge, toward the end's, 8dp in. */
    fun Density.pulled(pose: Pose, width: Float, height: Float): Paint {
        val scale = 1 - (1 - PULLED_SCALE) * pose.q
        val endEdge = if (isRtl) NavigationEvent.EDGE_LEFT else NavigationEvent.EDGE_RIGHT
        val x = if (motion == BackMotion.DROP || pose.edge == endEdge) 0f else towardEnd * pose.q * max(0f, width * (1 - PULLED_SCALE) / 2 - 8.dp.toPx())
        return Paint(scale, x, lift(height, scale, pose.dy), shaped = true)
    }

    /**
     * The screen below one sliding: shrunk with the pulled one, from a little toward the start, rising half as far, under a scrim.
     * Once the pulled one is let go to leave, it comes up to fill the window as [settled] runs from 0 to 1.
     */
    fun Density.under(pose: Pose, width: Float, height: Float, settled: Float = 0f): Paint {
        val scale = 1 - (1 - PULLED_SCALE) * pose.q
        return Paint(
            scale = lerp(scale, 1f, settled),
            x = lerp(-towardEnd * ENTER_SHIFT * width, 0f, settled),
            y = lerp(lift(height, scale, pose.dy) * PARALLAX, 0f, settled),
            scrim = SCRIM_ALPHA * (1 - settled),
            shaped = true,
        )
    }
}

/**
 * How the screens are drawn under what comes up over them all - the full video, the open player - however it comes and goes: set
 * further back the more of them is [covered], 0 to 1, and forward again as it leaves; a little already as it is [pulled] down.
 */
internal fun setBack(covered: Float, pulled: Float = 0f): Paint = if (covered <= 0f) Still else Paint(
    scale = lerp(1f, lerp(BEHIND_SCALE, FORWARD_SCALE, pulled), covered),
    scrim = SCRIM_ALPHA * covered,
    shaped = true,
)

/**
 * Has [gesture] follow the system's back while [isEnabled], and [onBack] go back as it is let go to; [onHold] as a finger begins
 * one. Asked of [canGoBack] as each event comes, as one can arrive after the last thing to go back from has gone.
 */
@Composable
internal fun BackGestureHandler(gesture: BackGesture, isEnabled: Boolean, canGoBack: () -> Boolean, onHold: () -> Unit = {}, onBack: () -> Unit) {
    gesture.isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val back = rememberNavigationEventState(Here, if (isEnabled) listOf(Here) else emptyList())
    gesture.state = back
    val view = LocalView.current
    val rounded = with(LocalDensity.current) { DefaultCorner.toPx() }
    LaunchedEffect(view, rounded) {
        gesture.corner = (if (Build.VERSION.SDK_INT >= 31) view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() else null) ?: rounded
    }
    val latestCanGoBack by rememberUpdatedState(canGoBack)
    val latestOnHold by rememberUpdatedState(onHold)
    LaunchedEffect(back) {
        snapshotFlow { back.transitionState }.collect { now ->
            val event = (now as? NavigationEventTransitionState.InProgress)?.latestEvent ?: return@collect
            if (!latestCanGoBack()) return@collect
            if (!gesture.isHeld) latestOnHold()
            gesture.hold(event)
        }
    }
    NavigationBackHandler(back, isBackEnabled = isEnabled, onBackCancelled = { gesture.cancel(scope) }, onBackCompleted = onBack)
}

/** What the back gesture goes between: one window, so one kind of place. */
private object Here : NavigationEventInfo()

/** The corner a pulled screen has where the window's own is not known. */
private val DefaultCorner = 32.dp

private const val PULLED_SCALE = 0.9f
internal const val SCRIM_ALPHA = 0.35f

/** How far back the screens stand, wholly covered, and how far forward a finger pulling what covers them brings them. */
private const val BEHIND_SCALE = 0.9f
private const val FORWARD_SCALE = 0.96f

/** How much of the finger's rise and fall the screen below follows: half, so it lies deeper. */
private const val PARALLAX = 0.5f
private const val CANCEL_MILLIS = 250
private val BackGestureEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
private val DecelerateEasing = Easing { 1 - (1 - it) * (1 - it) }
