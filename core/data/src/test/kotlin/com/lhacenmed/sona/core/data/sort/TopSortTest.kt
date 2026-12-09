package com.lhacenmed.sona.core.data.sort

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.sort.SortCriterion
import com.lhacenmed.sona.core.model.sort.SortDirection
import com.lhacenmed.sona.core.model.sort.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TopSortTest {

    private val byPlays = SortOrder(SortCriterion.PLAY_COUNT, SortDirection.DESCENDING)

    @Test
    fun `a list sorted by play count is sorted by top`() {
        assertEquals(SortOrder(SortCriterion.TOP, SortDirection.DESCENDING), LibrarySortSpecs.tracks.resolve(byPlays))
        assertEquals(SortOrder(SortCriterion.TOP, SortDirection.DESCENDING), LibrarySortSpecs.albums.resolve(byPlays))
    }

    @Test
    fun `playlists, which have no top, fall back to their default`() {
        assertNotEquals(SortCriterion.TOP, LibrarySortSpecs.playlists.resolve(byPlays).criterion)
        assertNotEquals(SortCriterion.PLAY_COUNT, LibrarySortSpecs.playlists.resolve(byPlays).criterion)
    }

    @Test
    fun `the most liked come first`() {
        val loved = ListEntry(track(1), liking = 1.2)
        val disliked = ListEntry(track(2), liking = 0.2)
        val sorted = LibrarySortSpecs.tracks.sort(listOf(disliked, loved), SortOrder(SortCriterion.TOP, SortDirection.DESCENDING), false)
        assertEquals(listOf(1L, 2L), sorted.map { it.track.id })
    }

    private fun track(id: Long) = Track(
        id = id, mediaStoreId = id, title = "t$id", artist = "a", artistId = 1L, album = "b", albumId = 1L, genre = null,
        genreId = null, path = "/$id", folderPath = "/", durationMs = 1L, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = 0L, coverArtUri = null, isManuallyScanned = false, isVideo = false,
    )
}
