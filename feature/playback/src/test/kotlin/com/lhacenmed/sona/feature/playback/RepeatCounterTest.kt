package com.lhacenmed.sona.feature.playback

import com.lhacenmed.sona.core.model.RepeatCount
import com.lhacenmed.sona.core.model.RepeatCountEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatCounterTest {

    private val counter = RepeatCounter()

    @Test
    fun `either end counts down the same, this time included, to its last time`() {
        for (end in RepeatCountEnd.entries) {
            counter.set(RepeatCount(3, end))
            assertTrue(counter.count.value!!.repeats)
            counter.onTransition(isRepeat = true)
            counter.onTransition(isRepeat = true)
            assertEquals(1, counter.count.value?.left)
            assertFalse(counter.count.value!!.repeats)
        }
    }

    @Test
    fun `paused, its last time pauses at its end, and the count is done`() {
        counter.set(RepeatCount(1, RepeatCountEnd.PAUSE))
        assertTrue(counter.count.value!!.pausesAtEnd)
        counter.onPausedAtEnd()
        assertNull(counter.count.value)
    }

    @Test
    fun `played on, its last time is the mode's, and done as it comes round`() {
        counter.set(RepeatCount(1, RepeatCountEnd.PLAY_ON))
        assertFalse(counter.count.value!!.pausesAtEnd)
        counter.onTransition(isRepeat = true)
        assertNull(counter.count.value)
    }

    @Test
    fun `another song taken up ends the count, and a pause before the last time does not`() {
        counter.set(RepeatCount(3, RepeatCountEnd.PAUSE))
        counter.onPausedAtEnd()
        assertEquals(3, counter.count.value?.left)
        counter.onTransition(isRepeat = false)
        assertNull(counter.count.value)
    }
}
