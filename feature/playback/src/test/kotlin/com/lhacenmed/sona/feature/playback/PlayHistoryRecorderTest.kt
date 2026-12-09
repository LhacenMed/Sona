package com.lhacenmed.sona.feature.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayHistoryRecorderTest {

    @Test
    fun `a song counts once really heard, a video at once`() {
        assertEquals(1_000L, countedAfterMs(isVideo = false))
        assertEquals(0L, countedAfterMs(isVideo = true))
    }
}
