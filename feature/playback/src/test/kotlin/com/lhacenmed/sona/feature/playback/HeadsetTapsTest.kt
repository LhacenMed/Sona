package com.lhacenmed.sona.feature.playback

import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadsetTapsTest {

    /** What is told of each number of taps given, one lot after another, with time enough between them to be apart. */
    private fun toldOf(vararg lots: Int): List<Int> = runBlocking {
        val told = mutableListOf<Int>()
        val headset = HeadsetTaps(this, windowMs = 20) { told += it }
        lots.forEach { taps ->
            repeat(taps) { headset.tap() }
            delay(100.milliseconds)
        }
        told
    }

    @Test
    fun `taps close together are told as one`() = assertEquals(listOf(1, 2, 3), toldOf(1, 2, 3))

    @Test
    fun `a fourth tap starts over`() = assertEquals(listOf(3, 1), toldOf(4))
}
