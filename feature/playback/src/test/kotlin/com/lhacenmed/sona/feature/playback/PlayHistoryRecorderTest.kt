package com.lhacenmed.sona.feature.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayHistoryRecorderTest {

    @Test
    fun `a song counts at half of it or four minutes, a video at once`() {
        assertEquals(90_000L, countedAfterMs(isVideo = false, durationMs = 180_000L))
        assertEquals(240_000L, countedAfterMs(isVideo = false, durationMs = 3_600_000L))
        assertEquals(0L, countedAfterMs(isVideo = true, durationMs = 3_600_000L))
    }
}
