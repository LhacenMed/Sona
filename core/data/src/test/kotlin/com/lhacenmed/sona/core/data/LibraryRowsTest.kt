package com.lhacenmed.sona.core.data

import com.lhacenmed.sona.core.data.sort.LibrarySortSpecs
import com.lhacenmed.sona.core.model.Download
import com.lhacenmed.sona.core.model.DownloadChoices
import com.lhacenmed.sona.core.model.DownloadOptions
import com.lhacenmed.sona.core.model.DownloadStatus
import com.lhacenmed.sona.core.model.LibraryRow
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.sort.SortCriterion
import com.lhacenmed.sona.core.model.sort.SortDirection
import com.lhacenmed.sona.core.model.sort.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryRowsTest {

    private val songs = listOf(track(1, "Apple", 10), track(2, "Mango", 40), track(3, "Kiwi", 30), track(4, "Zebra", 20))
    private fun byName(rows: List<LibraryRow>) = rows.sortedBy { it.sortedAs.title }
    private fun ids(rows: List<LibraryRow>) = rows.map { row -> row.tracks.map { it.id } }

    @Test
    fun `a playlist grouped is one row, by its own name, and what it holds is listed nowhere else`() {
        val rows = groupedRows(songs, listOf(group("Nights", songs[3], songs[0])), ::byName)
        assertEquals(listOf(listOf(3L), listOf(2L), listOf(4L, 1L)), ids(rows))
        assertEquals(2L, rows.last().sortedAs.durationMs)
        assertEquals(20L, rows.last().sortedAs.dateAddedSeconds)
    }

    @Test
    fun `every track is listed, one in two playlists in both`() {
        val rows = groupedRows(songs, listOf(group("A", songs[0], songs[1]), group("B", songs[1])), ::byName)
        assertEquals(songs.map { it.id }.toSet(), ids(rows).flatten().toSet())
        assertEquals(2, ids(rows).count { 2L in it })
    }

    @Test
    fun `a playlist with nothing of the tab's is not listed, and none grouped leaves the tab as it is sorted`() {
        val elsewhere = group("Videos", track(9, "Clip", 1))
        assertEquals(songs.map { listOf(it.id) }, ids(groupedRows(songs, listOf(elsewhere)) { error("Sorted for nothing") }))
    }

    @Test
    fun `what is downloaded of a playlist is in its order, whenever each was over, until sorted otherwise`() {
        val downloads = listOf(download(3, "C", 102, finishedAt = 5), download(1, "B", 100, finishedAt = 9), download(2, "A", 101, finishedAt = 1))
        val spec = LibrarySortSpecs.downloads
        assertEquals(listOf(1L, 2L, 3L), spec.sort(downloads, spec.resolve(null), true).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), spec.sort(downloads, SortOrder(SortCriterion.NAME, SortDirection.ASCENDING), true).map { it.id })
        assertEquals(listOf(3L, 2L, 1L), spec.sort(downloads, SortOrder(SortCriterion.PLAYLIST_ORDER, SortDirection.DESCENDING), true).map { it.id })
    }

    private fun group(name: String, vararg tracks: Track) = LibraryRow.Group(
        Playlist(id = 7, name = name, isBuiltIn = false, trackCount = tracks.size, videoCount = 0, cover = PlaylistCover.FirstTrack, coverArtUris = emptyList(), isGrouped = true),
        tracks.toList(),
    )

    private fun download(id: Long, title: String, createdAt: Long, finishedAt: Long) = Download(
        id = id, url = "u$id", title = title, choices = DownloadChoices(), options = DownloadOptions(), status = DownloadStatus.DONE, error = null, failure = null,
        createdAt = createdAt, thumbnailUrl = null, uploader = null, site = null, durationSeconds = null, savedPaths = emptyList(), sizeBytes = 0,
        finishedAt = finishedAt, startAt = null,
    )

    private fun track(id: Long, title: String, addedAt: Long) = Track(
        id = id, mediaStoreId = id, title = title, artist = "a", artistId = 1L, album = "b", albumId = 1L, genre = null,
        genreId = null, path = "/$id", folderPath = "/", durationMs = 1L, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = addedAt, coverArtUri = null, isManuallyScanned = false, isVideo = false,
    )
}
