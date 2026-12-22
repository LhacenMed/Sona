package com.lhacenmed.sona.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedTest {

    @Test
    fun `a slider reaches both ends, and no further`() {
        assertEquals(PlaybackSpeed.MIN, PlaybackSpeed.at(0f), 0f)
        assertEquals(PlaybackSpeed.MAX, PlaybackSpeed.at(1f), 0f)
        assertEquals(1f, PlaybackSpeed.positionOf(100f), 0f)
        assertEquals(0f, PlaybackSpeed.positionOf(0.01f), 0f)
    }

    @Test
    fun `every speed a slider sets stands where it was set`() {
        (2..160).map { it / 20f }.forEach { speed -> assertEquals(speed, PlaybackSpeed.at(PlaybackSpeed.positionOf(speed)), 0f) }
    }

    @Test
    fun `half and double speed are as far from normal`() {
        val normal = PlaybackSpeed.positionOf(1f)
        assertEquals(normal - PlaybackSpeed.positionOf(0.5f), PlaybackSpeed.positionOf(2f) - normal, 0.0001f)
    }

    @Test
    fun `a speed is written with no trailing zeros`() {
        assertEquals(listOf("1", "1.5", "0.33", "8"), listOf(1f, 1.5f, 0.33f, 8f).map(PlaybackSpeed::format))
    }
}
