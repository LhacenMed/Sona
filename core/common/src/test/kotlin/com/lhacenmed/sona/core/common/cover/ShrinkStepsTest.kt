package com.lhacenmed.sona.core.common.cover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShrinkStepsTest {

    @Test
    fun `a wide frame fills a square rather than fitting inside it`() {
        assertEquals(256 to 144, shrinkSteps(1920, 1080, 144, 144).last())
    }

    @Test
    fun `an upright frame fills a wide cover`() {
        val (width, height) = shrinkSteps(1080, 1920, 288, 162).last()
        assertEquals(288, width)
        assertTrue(height >= 162)
    }

    @Test
    fun `no step shrinks by much more than half`() {
        val steps = listOf(1920 to 1080) + shrinkSteps(1920, 1080, 144, 144)
        steps.zipWithNext().forEach { (from, to) -> assertTrue("$from to $to", to.first * 2 + 1 >= from.first && to.first < from.first) }
    }

    @Test
    fun `a frame too small to fill is left as it is`() {
        assertEquals(emptyList<Pair<Int, Int>>(), shrinkSteps(640, 360, 1000, 1000))
        assertEquals(emptyList<Pair<Int, Int>>(), shrinkSteps(640, 360, 640, 360))
    }
}
