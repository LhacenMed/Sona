package com.lhacenmed.sona.core.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** However a source spaces the words it times, a line's words spell the line out. */
class WordSpacingTest {

    private fun assertReads(lyrics: String, vararg lines: String) {
        val entries = if (LyricsUtils.isTtml(lyrics)) LyricsUtils.parseTtml(lyrics) else LyricsUtils.parseLyrics(lyrics)
        assertEquals(lines.toList(), entries.map { it.text })
        assertEquals("as the player draws it", lines.toList(), entries.map { entry -> entry.words!!.joinToString("") { it.text }.trim() })
    }

    private fun ttml(vararg lines: String) =
        """<tt xmlns="http://www.w3.org/ns/ttml"><body><div>${lines.withIndex().joinToString("") { (i, line) -> """<p begin="0:0$i.0" end="0:0$i.9">$line</p>""" }}</div></body></tt>"""

    private fun span(text: String, tenth: Int, second: Int = 0) = """<span begin="0:0$second.$tenth" end="0:0$second.${tenth + 1}">$text</span>"""

    @Test
    fun `a space after the word, before it, or past its closing time`() {
        assertReads("[00:01.00]<00:01.00>Brought <00:01.20>to <00:01.40>this", "Brought to this")
        assertReads("[00:01.00]<00:01.00> Brought<00:01.20> to<00:01.40> this", "Brought to this")
        assertReads("[00:01.00] <00:01.00> Brought <00:01.20> to <00:01.40> this", "Brought to this")
        assertReads("[00:01.00]<00:01.00>Brought<00:01.10> <00:01.20>to<00:01.30> <00:01.40>this<00:01.60>", "Brought to this")
    }

    @Test
    fun `a word closed before the next keeps its own time`() {
        val words = LyricsUtils.parseLyrics("[00:01.00]<00:01.00>Brought<00:01.10> <00:01.20>to<00:01.30>").single().words!!
        assertEquals(listOf(1.0 to 1.1, 1.2 to 1.3), words.map { it.startTime to it.endTime })
    }

    @Test
    fun `syllables stay one word`() {
        assertReads("[00:01.00]<00:01.00>Wi<00:01.20>ther <00:01.40>a<00:01.50>way", "Wither away")
        assertReads(ttml(span("wi", 0) + span("ther", 2) + " " + span("away", 4)), "wither away")
    }

    @Test
    fun `a space between TTML's tags, or within them`() {
        assertReads(ttml(span("Brought", 0) + " " + span("to", 2)), "Brought to")
        assertReads(ttml(span("Brought ", 0) + span("to ", 2) + span("this", 4)), "Brought to this")
        assertReads(ttml(span("Brought", 0) + span(" to", 2) + span(" this", 4)), "Brought to this")
    }

    @Test
    fun `a song with no spaces at all is parted at its words`() {
        val lines = listOf("Brought|to|this|world", "It|'s|their|choice|,|why", "Life|of|misery").mapIndexed { line, words ->
            "[00:0$line.00]" + words.split('|').withIndex().joinToString("") { (i, word) -> "<00:0$line.${i}0>$word" }
        }
        assertReads(lines.joinToString("\n"), "Brought to this world", "It's their choice, why", "Life of misery")
        val spans = (0..2).map { second -> listOf("Born", "dead", "again").withIndex().joinToString("\n") { (i, word) -> span(word, i * 2, second) } }
        assertReads(ttml(*spans.toTypedArray()), "Born dead again", "Born dead again", "Born dead again")
    }

    /** Every piece timed, nothing between any of them. */
    private fun runTogether(vararg lines: String) = lines.withIndex().joinToString("\n") { (line, pieces) ->
        "[00:0$line.00]" + pieces.split('|').withIndex().joinToString("") { (i, piece) -> "<00:0$line.${i}0>$piece" }
    }

    @Test
    fun `run together, a song is spaced as another source has it, its syllables kept in their words`() {
        val lyrics = runTogether("Brought|to|this|world|to|wi|ther|a|way", "It|'s|their|choice|,|why|can|'t|you|see|?", "hal|le|lu|jah", "Not|in|the|other")
        assertTrue(LyricsUtils.isRunTogether(lyrics))
        val reference = "[00:01.00]Brought to this world\n[00:03.00]to wither away\n[00:05.00]It's their choice, why can't you see?\n[00:07.00]Hallelujah!"
        val entries = LyricsUtils.partedAs(lyrics, listOf("Some other song", reference))
        assertEquals(listOf("Brought to this world to wither away", "It's their choice, why can't you see?", "Hallelujah!", "Not in the other"), entries.map { it.text })
        assertEquals(listOf("wi", "ther ", "a", "way"), entries[0].words!!.takeLast(4).map { it.text })
        assertEquals(entries.map { it.text }, entries.map { entry -> entry.words!!.joinToString("") { it.text }.trim() })
    }

    @Test
    fun `one line run together is parted in a song that is not, and a long word sung in pieces is left alone`() {
        val spaced = "[00:01.00]<00:01.00>Born <00:01.20>dead"
        assertReads("$spaced\n[00:02.00]<00:02.00>Brought<00:02.20>to<00:02.40>this<00:02.50>world<00:02.60>again", "Born dead", "Brought to this world again")
        assertReads("$spaced\n[00:02.00]<00:02.00>Hal<00:02.20>le<00:02.40>lu<00:02.50>jah", "Born dead", "Hallelujah")
    }

    @Test
    fun `a script written without spaces is given none`() {
        val lines = (0..3).map { "[00:0$it.00]<00:0$it.00>\u6211<00:0$it.20>\u7231<00:0$it.40>\u4f60" }
        assertReads(lines.joinToString("\n"), *Array(4) { "\u6211\u7231\u4f60" })
    }
}
