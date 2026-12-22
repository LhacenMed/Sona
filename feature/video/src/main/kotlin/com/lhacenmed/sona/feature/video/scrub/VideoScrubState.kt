package com.lhacenmed.sona.feature.video.scrub

import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs

/** How close the player's position has to come to where a scrub let go for the seek bar to follow it again. */
private const val SETTLE_TOLERANCE_MS = 1_000L

/** How long the seek bar waits for the player to catch up before following it wherever it is. */
private const val SETTLE_TIMEOUT_MS = 1_500L

/** How long the thumb is held, snapped, before it lets go and moves freely past where it was held - YouTube's. See [VideoScrubState.dragTo]. */
private const val SNAP_HOLD_MS = 3_000L

/**
 * A scrub through the video - by the seek bar's thumb or by a swipe across the picture, one and the same to everything
 * that shows it. The video plays on meanwhile - see `VideoPlayback.setScrubbing`: only letting go moves it, and letting
 * go where the scrub began - or snapped to where the video is - leaves it be. Let go by a stop instead - a chapter's start,
 * a bookmark - it goes to it exactly.
 * A scrub is through one video: should another take its place under the finger, it is called off - see [cancel].
 *
 * Each read of [targetMs] where it is drawn or laid out follows the finger without composing anything for it.
 */
@Stable
internal class VideoScrubState(
    private val onSeek: (Long) -> Unit,
    private val onSnapped: () -> Unit,
    private val now: () -> Long = SystemClock::uptimeMillis,
    /** Where letting go by a stop goes: there exactly, rather than near it as [onSeek] may. */
    private val onSeekExactly: (Long) -> Unit = onSeek,
) {
    var isActive by mutableStateOf(false)
        private set

    /** Where the scrub began. */
    var originMs by mutableLongStateOf(0L)
        private set

    /** Where the finger has taken it to. */
    var targetMs by mutableLongStateOf(0L)
        private set

    /** The seek track's place on the screen, which the preview stands over. */
    var trackBounds by mutableStateOf(Rect.Zero)

    /** Where the last scrub let go, until the player has caught up with it - and how long that may take. */
    private var settlingMs: Long? = null
    private var settlingUntilMs = 0L

    /** Whether a scrub was called off with the finger still down: nothing it does counts until it lifts. */
    private var isCancelled by mutableStateOf(false)

    /** Whether a finger scrubs, or has yet to lift from a scrub called off - the controls under it stay meanwhile. */
    val isHeld: Boolean get() = isActive || isCancelled

    /**
     * Whether the thumb stands snapped to where the video is - YouTube's release to cancel: letting go there seeks nowhere.
     */
    var isSnapped by mutableStateOf(false)
        private set

    /** Whether the thumb may snap the next time it comes near where the video is - see [dragTo]. */
    private var canSnap = false

    /** When the thumb snapped where it stands snapped. */
    private var snappedAtMs = 0L

    /** The stop - a chapter's start, or a bookmark - letting go now goes to: null where the thumb is by none. */
    var nearStopMs: Long? = null
        private set

    /** The stops that may take the thumb the next time it comes near: those it has been far enough from since it last did. */
    private val armedStops = HashSet<Long>()
    private var hasArmedStops = false

    /** Where the thumb was taken last - what a swipe passed over since is read from. */
    private var lastPositionMs = 0L

    fun begin(fromMs: Long) {
        if (isActive || isCancelled) return
        originMs = fromMs
        targetMs = fromMs
        settlingMs = null
        canSnap = false
        isSnapped = false
        nearStopMs = null
        armedStops.clear()
        hasArmedStops = false
        lastPositionMs = fromMs
        isActive = true
    }

    /** Takes the scrub to [positionMs]. */
    fun moveTo(positionMs: Long) {
        if (!isActive) return
        targetMs = positionMs
    }

    /**
     * Takes the scrub to [positionMs] under the thumb, the video at [playingMs] - YouTube's release to cancel. Having gone further
     * than [releaseRadiusMs] from where the video is, the thumb snaps to it whenever it comes within [snapRadiusMs] - or passes
     * right over it, within [releaseRadiusMs] - however fast it comes, and stays there. It lets go pulled out past
     * [releaseRadiusMs], to snap again as it comes back; or once held there [SNAP_HOLD_MS]: the thumb is being aimed there, so it
     * moves freely past it - until it has gone further than [releaseRadiusMs] from it, when it snaps again as it comes back,
     * held as afresh.
     *
     * Each of [stopsMs] is come by, left and come back to just the same - where the video is first, should both be in reach, or
     * once the thumb is nearer to it - but never holds the thumb, which stays under the finger: it is felt, and only letting go
     * there goes to it, however long it rested. Stops close together reach less far, so half of what lies between any two is
     * always free to stop in.
     */
    fun dragTo(positionMs: Long, playingMs: Long, snapRadiusMs: Long, releaseRadiusMs: Long, stopsMs: List<Long> = emptyList()) {
        if (!isActive) return
        val nowMs = now()
        val distanceMs = abs(positionMs - playingMs)
        val lastMs = lastPositionMs
        lastPositionMs = positionMs
        // A fast swipe can leap past one between two touches, never landing within the snap radius.
        fun isReached(atMs: Long, reach: Float = 1f) = abs(positionMs - atMs) <= snapRadiusMs * reach ||
            ((lastMs < atMs) != (positionMs < atMs) && abs(positionMs - atMs) <= releaseRadiusMs * reach)
        // A stop's share of the radii.
        fun reachOf(stopMs: Long): Float {
            val gapMs = stopsMs.minOfOrNull { if (it == stopMs) Long.MAX_VALUE else abs(it - stopMs) } ?: Long.MAX_VALUE
            return (gapMs / 4f / releaseRadiusMs.coerceAtLeast(1L)).coerceAtMost(1f)
        }
        fun isLeft(stopMs: Long) = abs(positionMs - stopMs) > releaseRadiusMs * reachOf(stopMs)
        // Those away from where the scrub began are in reach at once: a tap on one lands on it.
        if (!hasArmedStops) {
            hasArmedStops = true
            stopsMs.filterTo(armedStops) { abs(it - originMs) > releaseRadiusMs * reachOf(it) }
        }
        val stopMs = nearStopMs?.takeUnless { canSnap && isReached(playingMs) && distanceMs < abs(positionMs - it) }
        nearStopMs = stopMs
        if (isSnapped) {
            // Let go either way, it is armed again only once it has left: see canSnap below.
            if (nowMs - snappedAtMs >= SNAP_HOLD_MS || distanceMs > releaseRadiusMs) isSnapped = false
        } else if (stopMs != null) {
            if (isLeft(stopMs)) nearStopMs = null
        } else if (canSnap && isReached(playingMs)) {
            canSnap = false
            isSnapped = true
            snappedAtMs = nowMs
            onSnapped()
        } else {
            armedStops.filter { isReached(it, reachOf(it)) }.minByOrNull { abs(positionMs - it) }?.let { stop ->
                armedStops -= stop
                nearStopMs = stop
                onSnapped()
            }
        }
        if (distanceMs > releaseRadiusMs) canSnap = true
        stopsMs.forEach {
            if (isLeft(it) && it != nearStopMs) armedStops += it
        }
        targetMs = if (isSnapped) playingMs else positionMs
    }

    /** Lets go, the video going where the scrub reached - or left where it was, back where it began. */
    fun end() {
        isCancelled = false
        if (!isActive) return
        isActive = false
        val isReleasedToCancel = isSnapped
        val stop = nearStopMs
        isSnapped = false
        nearStopMs = null
        val goesToMs = stop ?: targetMs
        if (isReleasedToCancel || goesToMs == originMs) return
        settlingMs = goesToMs
        settlingUntilMs = now() + SETTLE_TIMEOUT_MS
        if (stop != null) onSeekExactly(stop) else onSeek(targetMs)
    }

    /**
     * Calls off the scrub, and whatever it was settling to: the video it was through has gone. It seeks nowhere, and the finger
     * still down moves nothing until it lifts - nor does what it lets go of, a position in a video no longer there.
     */
    fun cancel() {
        if (isActive) isCancelled = true
        isActive = false
        isSnapped = false
        nearStopMs = null
        settlingMs = null
    }

    /** Where the bar stands, the player being at [playerMs]: with the video while snapped to it, never jumping back after letting go. */
    fun shownPositionMs(playerMs: Long): Long {
        if (isActive) return if (isSnapped) playerMs else targetMs
        val settling = settlingMs ?: return playerMs
        if (abs(playerMs - settling) <= SETTLE_TOLERANCE_MS || now() >= settlingUntilMs) {
            settlingMs = null
            return playerMs
        }
        return settling
    }
}

/**
 * Where a preview [previewWidth] wide stands, centred over [thumbX] where it can be and kept [edgeMargin] inside a
 * screen [screenWidth] wide.
 */
internal fun previewLeft(thumbX: Float, previewWidth: Float, screenWidth: Float, edgeMargin: Float): Float {
    val furthest = (screenWidth - previewWidth - edgeMargin).coerceAtLeast(edgeMargin)
    return (thumbX - previewWidth / 2f).coerceIn(edgeMargin, furthest)
}
