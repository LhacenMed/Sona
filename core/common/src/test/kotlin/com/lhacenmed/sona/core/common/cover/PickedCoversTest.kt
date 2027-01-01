package com.lhacenmed.sona.core.common.cover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickedCoversTest {

    private val covers = List(200) { "content://media/audio/$it#1" }

    @Test
    fun `one seed picks the same covers whatever order they come in, and another picks others`() {
        val picked = pickedCoverArtUris(covers, seed = 5)
        assertEquals(12, picked.size)
        assertEquals(picked, pickedCoverArtUris(covers.shuffled() + covers, seed = 5))
        // The first four are what a pile shows: playlists made one after another share none of theirs, near as their ids are.
        val piles = (1..20).map { pickedCoverArtUris(covers, it).take(4) }
        assertEquals(piles.size, piles.toSet().size)
        assertTrue(piles.flatten().toSet().size > 50)
    }

    @Test
    fun `a cover not shown comes and goes unseen, and one edited keeps its place`() {
        val shown = pickedCoverArtUris(covers, 5).take(4)
        assertEquals(shown, pickedCoverArtUris(covers - pickedCoverArtUris(covers, 5).drop(4).toSet(), 5).take(4))
        val edited = covers.map { if (it == shown[1]) it.replace("#1", "#2") else it }
        assertEquals(shown.map { if (it == shown[1]) it.replace("#1", "#2") else it }, pickedCoverArtUris(edited, 5).take(4))
    }

    @Test
    fun `none without a picture is picked`() {
        assertEquals(listOf("a"), pickedCoverArtUris(listOf(null, "", "a", "a"), 1))
    }
}
