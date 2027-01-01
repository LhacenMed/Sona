package com.lhacenmed.sona.core.common.lifecycle

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOpeningTest {

    /** On real time, the rule being one of time alone: once open, each touch puts it off, and open already it holds nothing. */
    @Test
    fun `waits for the app to be open and left alone`() = runBlocking {
        val waited = measureTime {
            launch {
                AppOpening.end()
                delay(600.milliseconds)
                AppOpening.onTouched()
            }
            AppOpening.awaitOver()
        }
        assertTrue("$waited", waited in 3.5.seconds..5.seconds)
        assertTrue(measureTime { AppOpening.awaitOver() } < 1.seconds)
    }
}
