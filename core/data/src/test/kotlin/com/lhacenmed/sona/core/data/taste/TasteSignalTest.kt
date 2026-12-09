package com.lhacenmed.sona.core.data.taste

import com.lhacenmed.sona.core.database.entity.TasteSignalEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteSignalTest {

    private val day = 86_400_000L
    private val now = 1_000L * day

    private fun signal(kind: TasteSignal, daysAgo: Double, strength: Float = 1f) =
        TasteSignalEntity(1L, now - (daysAgo * day).toLong(), kind.name, strength)

    private fun weight(vararg signals: TasteSignalEntity) =
        tastesOf(emptyList(), emptyMap(), now, signals.sortedBy { it.at }).weightOf(1L, isFavorite = false, now)

    @Test
    fun `favoriting lifts a song, and each favoriting again lifts it more`() {
        val once = weight(signal(TasteSignal.FAVORITED, 10.0))
        assertTrue(once > 1.0)
        assertTrue(weight(signal(TasteSignal.FAVORITED, 20.0), signal(TasteSignal.FAVORITED, 10.0)) > once)
    }

    @Test
    fun `taken out and put straight back to be on top says liking, not less of it`() {
        val moved = weight(signal(TasteSignal.FAVORITED, 30.0), signal(TasteSignal.UNFAVORITED, 10.0), signal(TasteSignal.FAVORITED, 9.99))
        val twice = weight(signal(TasteSignal.FAVORITED, 30.0), signal(TasteSignal.FAVORITED, 9.99))
        assertEquals(twice, moved, 1e-9)
    }

    @Test
    fun `taken out of favorites for good lowers a song`() {
        assertTrue(weight(signal(TasteSignal.UNFAVORITED, 5.0)) < 1.0)
        assertTrue(weight(signal(TasteSignal.FAVORITED, 30.0), signal(TasteSignal.UNFAVORITED, 5.0)) < weight(signal(TasteSignal.FAVORITED, 30.0)))
    }

    @Test
    fun `queued to play next lifts a song more than queued last, and one of many songs queued less`() {
        val next = weight(signal(TasteSignal.QUEUED_NEXT, 1.0))
        assertTrue(next > weight(signal(TasteSignal.QUEUED_LAST, 1.0)))
        assertTrue(next > weight(signal(TasteSignal.QUEUED_NEXT, 1.0, strength = 0.2f)))
        assertTrue(weight(signal(TasteSignal.QUEUED_LAST, 1.0)) > 1.0)
    }

    @Test
    fun `a kind no longer known says nothing`() {
        assertEquals(1.0, weight(TasteSignalEntity(1L, now, "SHARED_LONG_AGO", 1f)), 1e-9)
    }
}
