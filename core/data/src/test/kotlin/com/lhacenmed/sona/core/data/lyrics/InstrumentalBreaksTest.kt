package com.lhacenmed.sona.core.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class InstrumentalBreaksTest {

    private fun breaks(lrc: String, songMs: Long) =
        LyricsUtils.insertInstrumentalBreaks(LyricsUtils.parseLyrics(lrc), songMs).map { Triple(it.time, it.text, it.isInstrumental to it.durationMs) }

    @Test
    fun `lyrics of nothing but blank lines are one break, the whole song long`() {
        assertEquals(listOf(Triple(0L, "", true to 180_000L)), breaks("[00:00.000]", 180_000))
        assertEquals(listOf(Triple(0L, "", true to 180_000L)), breaks("[00:00.00]\n[01:00.00]", 180_000))
    }

    @Test
    fun `a blank line between sung ones is a break until the next, standing for the intro and outro`() {
        val lines = breaks("[00:00.00]\n[00:20.00]Hello\n[00:40.00]\n[01:00.00]Bye\n[01:10.00]", 120_000)
        assertEquals(
            listOf(
                Triple(0L, "", true to 20_000L),
                Triple(20_000L, "Hello", false to 0L),
                Triple(40_000L, "", true to 20_000L),
                Triple(60_000L, "Bye", false to 0L),
                Triple(70_000L, "", true to 50_000L),
            ),
            lines,
        )
    }

    @Test
    fun `lyrics with no blank lines get their intro and outro as before`() {
        val lines = breaks("[00:10.00]Hello\n[00:20.00]Bye", 60_000)
        assertEquals(listOf(1_000L, 10_000L, 20_000L, 22_500L), lines.map { it.first })
    }
}
