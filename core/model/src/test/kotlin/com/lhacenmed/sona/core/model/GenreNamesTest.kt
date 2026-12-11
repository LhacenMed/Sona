package com.lhacenmed.sona.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class GenreNamesTest {
    @Test
    fun aTagIsSplitAtSemicolonsAndNullCharactersOnly() {
        assertEquals(listOf("Rock", "Pop"), genreNamesIn("Rock; Pop"))
        assertEquals(listOf("Rock", "Pop"), genreNamesIn("Rock;Pop;rock"))
        assertEquals(listOf("Rock", "Pop"), genreNamesIn("Rock\u0000Pop"))
        assertEquals(listOf("R&B/Soul"), genreNamesIn("R&B/Soul"))
        assertEquals(listOf("Folk, World, & Country"), genreNamesIn("Folk, World, & Country"))
        assertEquals(emptyList<String>(), genreNamesIn(" ; "))
        assertEquals(emptyList<String>(), genreNamesIn(null))
    }

    @Test
    fun joinedNamesReadBackAsTheyWere() {
        val names = listOf("Rock", "A;B")
        assertEquals("Rock; A\\;B", joinedGenreNames(names))
        assertEquals(names, genreNamesIn(joinedGenreNames(names)))
    }
}
