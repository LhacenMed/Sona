package com.lhacenmed.sona.core.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnhancedLrcWordsTest {

    @Test
    fun `each word is sung from its time until the next word's, the last until the next line`() {
        val lines =
            LyricsUtils.parseLyrics(
                "[00:06.44]<00:06.44>All <00:06.84>my <00:07.06>friends\n[00:07.50]<00:07.50>Wait <00:07.80>for <00:08.10>",
            )
        assertEquals("All my friends", lines[0].text)
        assertEquals(
            listOf(Triple("All ", 6.44, 6.84), Triple("my ", 6.84, 7.06), Triple("friends", 7.06, 7.50)),
            lines[0].words!!.map { Triple(it.text, it.startTime, it.endTime) },
        )
        // A closing time ends the last word where it says.
        assertEquals(Triple("for", 7.80, 8.10), lines[1].words!!.last().let { Triple(it.text, it.startTime, it.endTime) })
    }

    @Test
    fun `a last word with nothing after it is held a second at most`() {
        val words = LyricsUtils.parseLyrics("[00:01.00]<00:01.00>Hi <00:01.50>there\n[00:30.00]Next")[0].words!!
        assertEquals(2.50, words.last().endTime, 1e-9)
    }

    @Test
    fun `a plain LRC line has no words`() {
        assertNull(LyricsUtils.parseLyrics("[00:01.00]Hello there")[0].words)
    }
}
