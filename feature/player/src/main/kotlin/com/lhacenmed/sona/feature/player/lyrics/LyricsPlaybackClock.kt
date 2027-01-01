package com.lhacenmed.sona.feature.player.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.lhacenmed.sona.feature.playback.Playhead
import kotlin.math.abs
import kotlin.math.exp
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * The time the lyrics are drawn at, frame by frame, from the player's [Playhead].
 *
 * The player's reading is not the time now but the time its own thread last wrote down, which it does every so often:
 * read every frame, it stands still for a few frames, then leaps. Drawn as it is, the words fill in fits and starts. So
 * while the player plays, this time moves on with the frames at the player's own speed, always - and the player's
 * readings only trim that pace, a little faster or slower, to stay in step with them: only a reading that has just
 * changed says where the player is, and that one is taken as a moment old. Time never stalls, and never goes back.
 *
 * It goes back only where the player says it went somewhere - one of its [Playhead.jumps] - or the finger on the seek bar
 * takes it: the lyrics take any step back for a seek, every word's fill starting over. While the player is stopped it is
 * where the player is - held where it got a frame ahead as the player stopped.
 */
internal class LyricsPlaybackClock {
    private var previousFrameNanos = Long.MIN_VALUE
    private var positionMs = 0.0
    private var jumps = Int.MIN_VALUE
    private var previousReadingMs = Long.MIN_VALUE

    /** How much faster - slower while negative - than the player's speed this time moves, to come into step with it. */
    private var trim = 0.0
    private var sinceFreshReadingMs = 0.0

    fun reset(playhead: Playhead, scrubPositionMs: Long?): Long {
        val reading = (scrubPositionMs ?: playhead.positionMs).coerceAtLeast(0L)
        positionMs = reading.toDouble()
        jumps = playhead.jumps
        previousReadingMs = reading
        previousFrameNanos = Long.MIN_VALUE
        trim = 0.0
        return reading
    }

    fun update(playhead: Playhead, frameTimeNanos: Long, scrubPositionMs: Long?): Long {
        val reading = (scrubPositionMs ?: playhead.positionMs).coerceAtLeast(0L)
        val previous = previousFrameNanos
        previousFrameNanos = frameTimeNanos
        val elapsedMs = if (previous == Long.MIN_VALUE || frameTimeNanos <= previous) 0.0 else (frameTimeNanos - previous) / NANOS_PER_MILLISECOND
        val jumped = playhead.jumps != jumps
        jumps = playhead.jumps
        val isFresh = reading != previousReadingMs
        previousReadingMs = reading
        when {
            scrubPositionMs != null || jumped -> {
                positionMs = reading.toDouble()
                trim = 0.0
            }
            !playhead.isAdvancing -> {
                trim = 0.0
                if (reading >= positionMs || positionMs - reading > IN_STEP_MS) positionMs = reading.toDouble()
            }
            else -> {
                val speed = playhead.speed.takeIf { it.isFinite() && it > 0f }?.toDouble() ?: 1.0
                positionMs += elapsedMs * speed * (1.0 + trim)
                if (isFresh) {
                    sinceFreshReadingMs = 0.0
                    // Written down at some moment since the last frame: half a frame old, taken together.
                    val errorMs = reading + elapsedMs / 2 * speed - positionMs
                    if (abs(errorMs) > LOST_MS) {
                        positionMs = reading.toDouble()
                        trim = 0.0
                    } else {
                        trim = (errorMs / CATCH_UP_MS).coerceIn(-MAX_TRIM, MAX_TRIM)
                    }
                } else {
                    sinceFreshReadingMs += elapsedMs
                    if (sinceFreshReadingMs > STALE_MS) trim = 0.0
                }
            }
        }
        if (playhead.durationMs > 0L) positionMs = positionMs.coerceAtMost(playhead.durationMs.toDouble())
        return positionMs.toLong()
    }

    private companion object {
        const val NANOS_PER_MILLISECOND = 1_000_000.0

        /** How far ahead of a stopped player the time may be held - where it got as the player stopped. */
        const val IN_STEP_MS = 150.0

        /** Further than this from the player with no jump told of, the time is lost: it goes to the player's at once. */
        const val LOST_MS = 1_000.0

        /** How long a difference from the player takes to make up - unhurried, so the pace never visibly changes. */
        const val CATCH_UP_MS = 500.0

        /** The most the pace is trimmed by: a word sung 8% faster or slower than heard is not seen as such. */
        const val MAX_TRIM = 0.08

        /** Readings this long unchanged say nothing more: the pace goes back to the player's own until one comes. */
        const val STALE_MS = 1_000.0
    }
}

/**
 * Where the lyrics are, read on every frame while the screen is started and [isFollowing] - the seek bar's position
 * while it is held - through a [LyricsPlaybackClock]. Every drawing of the lyrics follows it.
 *
 * Laid out but not [isShown], the lyrics are only kept on the line playing: it is read a few times a second.
 */
@Composable
internal fun rememberLyricsPlaybackPosition(
    isFollowing: Boolean,
    isShown: Boolean,
    playhead: () -> Playhead,
    sliderPositionProvider: () -> Long?,
): State<Long> {
    val lifecycleOwner = LocalLifecycleOwner.current
    val clock = remember { LyricsPlaybackClock() }
    val position = remember { mutableLongStateOf(clock.reset(playhead(), sliderPositionProvider())) }
    val latestPlayhead = rememberUpdatedState(playhead)
    val latestSliderPositionProvider = rememberUpdatedState(sliderPositionProvider)

    LaunchedEffect(lifecycleOwner, clock, isFollowing, isShown) {
        if (!isFollowing) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            position.longValue = clock.reset(latestPlayhead.value(), latestSliderPositionProvider.value())
            while (isActive && !isShown) {
                delay(HIDDEN_READ_INTERVAL_MS.milliseconds)
                position.longValue = clock.reset(latestPlayhead.value(), latestSliderPositionProvider.value())
            }
            // On the display's own frames: what is heard does not wait for a frame held up, as the app's animations do.
            withContext(AndroidUiDispatcher.Main) {
                while (isActive) {
                    withFrameNanos { frameTimeNanos ->
                        position.longValue = clock.update(latestPlayhead.value(), frameTimeNanos, latestSliderPositionProvider.value())
                    }
                }
            }
        }
    }
    return position
}

private const val HIDDEN_READ_INTERVAL_MS = 250L
