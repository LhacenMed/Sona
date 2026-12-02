package com.lhacenmed.sona.feature.library

import com.lhacenmed.sona.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueFromTest {

    private fun item(id: Long, isVideo: Boolean = true) = Track(
        id = id, mediaStoreId = id, title = "$id", artist = "", artistId = 0, album = "", albumId = 0, genre = null, genreId = null,
        path = "/v/$id", folderPath = "/v", durationMs = 1_000, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = 0, coverArtUri = null, isManuallyScanned = false, isVideo = isVideo,
    )

    private val episodes = listOf(item(1), item(2), item(3), item(4))

    @Test
    fun `carries on from the first video not watched, once one before it was`() {
        assertEquals(3L, continueFrom(episodes, setOf(1L, 2L))?.id)
        // Watched out of order: still the first one left, in the list's order.
        assertEquals(2L, continueFrom(episodes, setOf(1L, 3L))?.id)
    }

    @Test
    fun `nothing to carry on from at the top, nor once every one is watched`() {
        assertNull(continueFrom(episodes, emptySet()))
        assertNull(continueFrom(episodes, setOf(2L, 3L)))
        assertNull(continueFrom(episodes, setOf(1L, 2L, 3L, 4L)))
    }

    @Test
    fun `songs before the videos are not what was watched`() {
        assertNull(continueFrom(listOf(item(9, isVideo = false)) + episodes, emptySet()))
        assertEquals(2L, continueFrom(listOf(item(9, isVideo = false)) + episodes, setOf(1L))?.id)
    }
}
