package com.lhacenmed.sona.feature.player.lyrics

import com.mocharealm.accompanist.lyrics.core.model.SyncedLyrics
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsStepsTest {
    private fun line(start: Int, end: Int) =
        KaraokeLine.MainKaraokeLine(
            syllables = listOf(KaraokeSyllable(content = "la", start = start, end = end)),
            translation = null,
            alignment = KaraokeAlignment.Start,
            start = start,
            end = end,
            phonetic = null,
            accompanimentLines = null,
        )

    // An intro over 5 s, a short gap, then a long pause: dots before the first line and in the long pause only.
    private val steps = SyncedLyrics(listOf(line(8_000, 10_000), line(11_000, 13_000), line(20_000, 22_000))).steps()

    @Test
    fun pausesAreWhereTheKaraokeViewShowsDots() {
        assertEquals(
            listOf("pause 0-8000", "line 0", "line 1", "pause 13000-20000", "line 2"),
            steps.map {
                when (it) {
                    is LyricsStep.Pause -> "pause ${it.start}-${it.end}"
                    is LyricsStep.Line -> "line ${it.index}"
                }
            },
        )
    }

    @Test
    fun aLineShowsFromItsOwnStartNeverBefore() {
        assertEquals(0, steps.indexAt(7_999))
        assertEquals(1, steps.indexAt(8_000))
        // Between two lines close together, the line sung stays until the next one begins.
        assertEquals(1, steps.indexAt(10_999))
        assertEquals(2, steps.indexAt(11_000))
        assertEquals(3, steps.indexAt(13_000))
    }
}
