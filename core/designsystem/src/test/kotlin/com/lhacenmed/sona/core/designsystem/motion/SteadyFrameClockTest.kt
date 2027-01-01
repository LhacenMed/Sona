package com.lhacenmed.sona.core.designsystem.motion

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SteadyFrameClockTest {

    @Test
    fun `a stall counts as one frame, and all else as it is`() = runBlocking {
        // A display at 120, a second asking within a frame, 24 a second, then held up for 260 ms.
        val frames = listOf(1_000L, 1_008L, 1_008L, 1_050L, 1_310L, 1_318L).map { it * 1_000_000 }.iterator()
        val clock = SteadyFrameClock(
            object : MonotonicFrameClock {
                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(frames.next())
            },
        )
        val times = List(6) { clock.withFrameNanos { it } / 1_000_000 }
        assertEquals(listOf(8L, 0L, 42L, 16L, 8L), times.zipWithNext { a, b -> b - a })
    }
}
