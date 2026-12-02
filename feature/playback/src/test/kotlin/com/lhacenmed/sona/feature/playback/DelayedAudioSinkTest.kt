package com.lhacenmed.sona.feature.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class DelayedAudioSinkTest {

    @Test
    fun `the picture runs ahead of sound heard later, and behind sound heard earlier`() {
        assertEquals(5_200_000L, pictureTimeUs(soundUs = 5_000_000L, startUs = 0L, delayMs = 200L, speed = 1f))
        assertEquals(4_800_000L, pictureTimeUs(soundUs = 5_000_000L, startUs = 0L, delayMs = -200L, speed = 1f))
    }

    @Test
    fun `the delay is as long in real time at any speed`() {
        assertEquals(5_400_000L, pictureTimeUs(soundUs = 5_000_000L, startUs = 0L, delayMs = 200L, speed = 2f))
    }

    @Test
    fun `the picture waits where the sound began, never going back past it`() {
        assertEquals(3_000_000L, pictureTimeUs(soundUs = 3_050_000L, startUs = 3_000_000L, delayMs = -200L, speed = 1f))
        assertEquals(2_990_000L, pictureTimeUs(soundUs = 2_990_000L, startUs = 3_000_000L, delayMs = -200L, speed = 1f))
    }
}
