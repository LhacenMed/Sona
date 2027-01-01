package com.lhacenmed.sona.core.designsystem.motion

import androidx.compose.runtime.MonotonicFrameClock

/** Longer than this between two frames and nothing was seen to move: the app was held up. No display is this slow - 24 a second is 42 ms. */
private const val STALL_NANOS = 50_000_000L

/** What a stall counts for: one frame. */
private const val FRAME_NANOS = 16_000_000L

/**
 * The time animations run on: [frames]' own, but for a stall, which counts as one frame.
 *
 * What opens is built as it starts to move - a player, a screen, all the longer the first time - and by the time it is drawn, an
 * animation told the time as it is would be nearly over: it was there at once, its way in never seen. On this time it waits for
 * what it moves. Only for motion: what keeps step with something heard reads the frames' own.
 */
internal class SteadyFrameClock(private val frames: MonotonicFrameClock) : MonotonicFrameClock {
    private var lastFrame = 0L
    private var time = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R = frames.withFrameNanos { frame ->
        // Asked several times within one frame, it says the same.
        val passed = frame - lastFrame
        time += if (passed > STALL_NANOS) FRAME_NANOS else passed
        lastFrame = frame
        onFrame(time)
    }
}
