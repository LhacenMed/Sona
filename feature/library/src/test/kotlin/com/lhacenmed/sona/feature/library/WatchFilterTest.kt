package com.lhacenmed.sona.feature.library

import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.model.LibraryRow
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchFilterTest {

    private fun item(id: Long, isVideo: Boolean) = Track(
        id = id, mediaStoreId = id, title = "$id", artist = "", artistId = 0, album = "", albumId = 0, genre = null, genreId = null,
        path = "/v/$id", folderPath = "/v", durationMs = 1_000, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = 0, coverArtUri = null, isManuallyScanned = false, isVideo = isVideo,
    )

    private val list = LibraryContent.Ready(listOf(item(1, isVideo = true), item(2, isVideo = false), item(3, isVideo = true)))

    private fun shown(filter: WatchFilter) = list.filteredBy(filter, watchedVideoIds = setOf(3L)).itemsOrEmpty.map { it.id }

    @Test
    fun `each filter shows its own videos, and a song only where everything is shown`() {
        assertEquals(listOf(1L, 2L, 3L), shown(WatchFilter.ALL))
        assertEquals(listOf(1L), shown(WatchFilter.UNWATCHED))
        assertEquals(listOf(3L), shown(WatchFilter.WATCHED))
    }

    @Test
    fun `a playlist grouped stands for those of its videos a filter shows, and is gone with the last of them`() {
        val playlist = Playlist(id = 9, name = "Trip", isBuiltIn = false, trackCount = 2, videoCount = 2, cover = PlaylistCover.FirstTrack, coverArtUris = emptyList(), isGrouped = true)
        val rows = LibraryContent.Ready<LibraryRow>(listOf(LibraryRow.Group(playlist, listOf(item(1, isVideo = true), item(3, isVideo = true)))))
        fun shown(filter: WatchFilter, watched: Set<Long>) = rows.showing(filter, watched).itemsOrEmpty.map { row -> row.tracks.map { it.id } }
        assertEquals(listOf(listOf(1L)), shown(WatchFilter.UNWATCHED, watched = setOf(3L)))
        assertEquals(listOf(listOf(1L, 3L)), shown(WatchFilter.ALL, watched = setOf(3L)))
        assertEquals(emptyList<List<Long>>(), shown(WatchFilter.UNWATCHED, watched = setOf(1L, 3L)))
    }

    @Test
    fun `a list still loading is not an empty one`() {
        assertEquals(LibraryContent.Loading, LibraryContent.Loading.filteredBy(WatchFilter.WATCHED, emptySet()))
    }
}
