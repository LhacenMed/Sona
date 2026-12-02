package com.lhacenmed.sona.core.data.taste

import com.lhacenmed.sona.core.database.entity.ListenEntity
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TasteTest {

    private val day = 86_400_000L
    private val now = 1_000L * day

    private fun listen(trackId: Long, daysAgo: Long, share: Float, isSkipped: Boolean = false, isChosen: Boolean = false, offsetMs: Long = 0) =
        ListenEntity(trackId, now - daysAgo * day + offsetMs, 0, (share * 200_000).toLong(), share >= 0.5f, false, share, isChosen, isSkipped)

    private fun weight(vararg listens: ListenEntity, undated: Int = 0, isFavorite: Boolean = false) =
        tastesOf(listens.sortedBy { it.startedAt }, mapOf(1L to undated).filterValues { it > 0 }, now).weightOf(1L, isFavorite, now)

    private fun often(share: Float, isSkipped: Boolean = false, isChosen: Boolean = false, times: Int = 10) =
        (1..times).map { listen(1, it * 3L, share, isSkipped, isChosen) }.toTypedArray()

    @Test
    fun `an unheard song is neutral, one skip barely matters and many do`() {
        assertEquals(1.0, weight(), 0.001)
        assertTrue(weight(listen(1, 5, 0.02f, isSkipped = true)) > 0.7)
        assertTrue(weight(*often(0.02f, isSkipped = true)) < 0.5)
    }

    @Test
    fun `hearing most of a song is liking it, skipped on or not`() {
        assertTrue(weight(*often(0.7f, isSkipped = true)) > 1.0)
        assertTrue(weight(*often(1f)) > weight(*often(0.7f, isSkipped = true)))
        assertTrue(weight(*often(1f, isChosen = true)) > weight(*often(1f)))
    }

    @Test
    fun `stopping early, or leaving a song that was asked for, never speaks against it`() {
        assertTrue(weight(*often(0.05f)) > 0.95)
        assertTrue(weight(*often(0.05f, isSkipped = true, isChosen = true)) > 0.95)
    }

    @Test
    fun `skipping a song just heard is being tired of it`() {
        val heard = listen(1, 5, 1f)
        val again = listen(1, 5, 0.02f, isSkipped = true, offsetMs = day / 2)
        assertEquals(weight(heard), weight(heard, again), 0.001)
    }

    @Test
    fun `skips one after another are looking for a song`() {
        val skip = listen(1, 5, 0.02f, isSkipped = true)
        val others = (1L..3L).map { listen(10 + it, 5, 0.02f, isSkipped = true, offsetMs = it * 5_000) }.toTypedArray()
        assertTrue(weight(skip, *others) > weight(skip))
        assertTrue(weight(skip, *others) > 0.95)
    }

    @Test
    fun `taste is bounded, fades and rests what was just heard`() {
        assertTrue(weight(*often(1f, isChosen = true, times = 200), isFavorite = true) in 3.0..4.0)
        assertTrue(weight(*often(0f, isSkipped = true, times = 200)) in 0.25..0.4)
        assertTrue(weight(listen(1, 700, 1f)) < weight(listen(1, 5, 1f)))
        assertTrue(weight(listen(1, 0, 1f)) < 0.2)
        assertTrue(weight(undated = 50) > 1.0)
    }

    @Test
    fun `favorites are told apart by how they are listened to`() {
        val unheard = weight(isFavorite = true)
        val heard = weight(*often(1f, times = 6), isFavorite = true)
        val heardOften = weight(*often(1f, times = 40), isFavorite = true)
        val chosen = weight(*often(1f, isChosen = true, times = 40), isFavorite = true)
        val skipped = weight(*often(0.02f, isSkipped = true), isFavorite = true)
        assertEquals(listOf(skipped, unheard, heard, heardOften, chosen), listOf(chosen, heard, skipped, heardOften, unheard).sorted())
        assertTrue(unheard > weight())
        assertTrue(chosen > 1.5 * heard)
        // The heart matters less the more is known.
        val known = often(1f, times = 40)
        assertTrue(heardOften / weight(*known) < unheard / weight())
    }

    @Test
    fun `a shuffle holds everything once, the liked sooner`() {
        val random = Random(7)
        val weights = List(20) { if (it == 0) 3.0 else 1.0 }
        val places = (1..2_000).map {
            val order = shuffledByWeight(weights, List(20) { null }, random)
            assertEquals((0 until 20).toSet(), order.toSet())
            order.indexOf(0)
        }
        assertTrue(places.average() < 6.0)
        // Never always first: it is still a shuffle.
        assertTrue(places.count { it == 0 } < 600)
    }

    @Test
    fun `an artist is not heard twice in a row while another is near`() {
        val artists = List(20) { if (it < 10) 1L else 2L }
        repeat(50) { seed ->
            val order = shuffledByWeight(List(20) { 1.0 }, artists, Random(seed))
            assertTrue(order.take(10).zipWithNext().all { (a, b) -> artists[a] != artists[b] })
        }
    }
}
