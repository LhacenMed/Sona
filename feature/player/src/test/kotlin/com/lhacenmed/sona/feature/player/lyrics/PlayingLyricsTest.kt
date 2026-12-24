package com.lhacenmed.sona.feature.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayingLyricsTest {
    private fun linesOf(lyrics: String, atMs: Long) = LyricsTimeline.parse(lyrics, durationMs = 60_000).linesAt(atMs)

    @Test
    fun `the line sung, and the next to be`() {
        val lyrics = "[00:10.00]Brought to this world\n[00:14.00]To wither away"
        assertEquals("before the first, a note", LyricsLines("\u266A", "Brought to this world"), linesOf(lyrics, 2_000))
        assertEquals(LyricsLines("Brought to this world", "To wither away"), linesOf(lyrics, 11_000))
        assertEquals(LyricsLines("To wither away", null), linesOf(lyrics, 15_000))
    }

    @Test
    fun `plain lyrics show how they begin, and a song with none nothing`() {
        assertEquals(LyricsLines("Brought to this world", "To wither away"), linesOf("Brought to this world\n\nTo wither away", 30_000))
        assertEquals(LyricsLines(null, null), linesOf("", 30_000))
    }
}
