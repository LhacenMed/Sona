package com.lhacenmed.sona.feature.player.lyrics

import com.lhacenmed.sona.feature.playback.Playhead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsPlaybackClockTest {

    private val frameNanos = 16_666_667L
    private val clock = LyricsPlaybackClock()
    private var frame = 0L

    private fun next(positionMs: Long, advancing: Boolean = true, jumps: Int = 0, scrubMs: Long? = null): Long =
        clock.update(
            Playhead(trackId = 1, positionMs = positionMs, isAdvancing = advancing, speed = 1f, durationMs = 0, jumps = jumps),
            ++frame * frameNanos,
            scrubMs,
        )

    private fun start(positionMs: Long) {
        clock.reset(Playhead(1, positionMs, false, 1f, 0, 0), null)
    }

    @Test
    fun `never steps back while the player corrects its own reading`() {
        start(10_000)
        var previous = next(10_000)
        repeat(600) { i ->
            // The player on time, read at a different moment of each frame, and corrected by up to 60 ms now and then.
            val jitter = (i % 7 - 3).toLong() + if (i % 45 == 0) (if (i % 90 == 0) -60L else 60L) else 0L
            val position = next(10_000 + (i * 16.667).toLong() + jitter)
            assertTrue("stepped back from $previous to $position", position >= previous)
            previous = position
        }
        assertTrue("drifted away from the player", kotlin.math.abs(previous - (10_000 + 599 * 16.667).toLong()) < 30)
    }

    @Test
    fun `moves on every frame at the player's pace`() {
        start(0)
        next(0)
        val steps = (1..60).map { next((it * 16.667).toLong()) }.zipWithNext { a, b -> b - a }
        assertTrue("uneven steps: $steps", steps.all { it in 15..18 })
    }

    @Test
    fun `stopping holds where it is, a frame ahead or not, and stays there`() {
        start(5_000)
        next(5_000)
        val atStop = next(5_016)
        val held = next(5_010, advancing = false)
        assertEquals(atStop, held)
        repeat(30) { assertEquals(held, next(5_010, advancing = false)) }
        // Playing on from there moves on, never back.
        var previous = held
        repeat(30) { i ->
            val position = next(5_010 + ((i + 1) * 16.667).toLong())
            assertTrue(position >= previous)
            previous = position
        }
    }

    @Test
    fun `a jump the player tells of is gone to at once, back as well as on`() {
        start(60_000)
        next(60_000)
        assertEquals(59_900L, next(59_900, jumps = 1))
        assertEquals(12_000L, next(12_000, jumps = 2))
        assertEquals(90_000L, next(90_000, jumps = 3))
    }

    @Test
    fun `the seek bar is followed exactly, back as well as on`() {
        start(30_000)
        next(30_000)
        assertEquals(29_995L, next(30_000, scrubMs = 29_995))
        assertEquals(29_900L, next(30_000, scrubMs = 29_900))
        assertEquals(31_000L, next(30_000, scrubMs = 31_000))
    }

    /** The player's reading as it really comes: written down every [everyMs] by its own thread, standing still between. */
    private fun steppedReading(trueMs: Double, everyMs: Int): Long = (trueMs / everyMs).toLong() * everyMs

    private fun playsEvenlyAgainst(everyMs: Int) {
        start(20_000)
        next(20_000)
        val positions = (1..240).map { i -> next(steppedReading(20_000 + i * 16.667, everyMs)) }
        // Every frame moves on by about a frame's time: no frame stands still, none leaps.
        val steps = positions.zipWithNext { a, b -> b - a }
        assertTrue("uneven against readings every $everyMs ms: $steps", steps.all { it in 14..20 })
        // And in step with the song itself.
        val trueEnd = 20_000 + 240 * 16.667
        assertTrue("out of step against readings every $everyMs ms: ${positions.last()} for $trueEnd", kotlin.math.abs(positions.last() - trueEnd) < 25)
    }

    @Test
    fun `moves on evenly however seldom the player writes its position down`() {
        listOf(10, 23, 50, 100, 200).forEach(::playsEvenlyAgainst)
    }
}
