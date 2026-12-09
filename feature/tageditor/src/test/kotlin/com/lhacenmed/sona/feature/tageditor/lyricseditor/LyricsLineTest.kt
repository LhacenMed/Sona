package com.lhacenmed.sona.feature.tageditor.lyricseditor

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsLineTest {

    private var id = 0L
    private fun linesOf(raw: String) = lyricsLinesOf(raw) { id++ }?.map { it.timeMs to it.text }

    @Test
    fun `plain lyrics keep their blank lines`() {
        assertEquals(listOf(0L to "one", 0L to "", 0L to "two"), linesOf("one\n\ntwo"))
        assertEquals("one\n\ntwo", lyricsTextOf(listOf(LyricsLine(1, 0, "one"), LyricsLine(2, 0, ""), LyricsLine(3, 0, "two"))))
    }

    @Test
    fun `blank lines alone are kept timed, so a song with no words keeps them`() {
        val text = lyricsTextOf(listOf(LyricsLine(1, 0, ""), LyricsLine(2, 0, "")))
        assertEquals("[00:00.000]\n[00:00.000]", text)
        assertEquals(listOf(0L to "", 0L to ""), linesOf(text))
    }

    @Test
    fun `timed lyrics keep a blank timed line, but not the file's spacing between lines`() {
        assertEquals(listOf(1_000L to "a", 2_000L to ""), linesOf("[00:01.00]a\n\n[00:02.00]"))
    }
}
