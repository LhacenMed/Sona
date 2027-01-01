package com.lhacenmed.sona.feature.library.playlist

import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.model.PlaylistCover
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistShelvesTest {

    private fun playlist(id: Long, isPinned: Boolean = false, isDownloaded: Boolean = false, isChannel: Boolean = false, folder: String? = null) = Playlist(
        id = id, name = "p$id", isBuiltIn = false, trackCount = 1, videoCount = 0, cover = PlaylistCover.FirstTrack, coverArtUris = emptyList(),
        isPinned = isPinned, isDownloaded = isDownloaded, isChannel = isChannel, folder = folder,
    )

    private fun keys(rows: List<PlaylistsRow>?) = rows?.map { it.key }

    @Test
    fun `each playlist stands on one shelf, by where it came from unless pinned or put in a folder`() {
        val shelves = shelvesOf(
            listOf(
                playlist(1, isPinned = true, isDownloaded = true), playlist(2), playlist(3, isDownloaded = true),
                playlist(4, isDownloaded = true, isChannel = true), playlist(5, isDownloaded = true, folder = "Chess"), playlist(6, folder = "arabic"),
            ),
        )
        // The pinned one is on none: it stands over them all.
        assertEquals(false, shelves.values.flatten().any { it.key == "playlist-1" })
        assertEquals(listOf("folder-arabic", "folder-Chess", "playlist-2"), keys(shelves[PlaylistShelf.MADE]))
        assertEquals(listOf("playlist-3"), keys(shelves[PlaylistShelf.DOWNLOADED]))
        assertEquals(listOf("playlist-4"), keys(shelves[PlaylistShelf.CHANNELS]))
    }

    @Test
    fun `a shelf with nothing on it is not there`() {
        assertEquals(setOf(PlaylistShelf.MADE), shelvesOf(listOf(playlist(1))).keys)
        assertEquals(emptySet<PlaylistShelf>(), shelvesOf(emptyList()).keys)
    }

    @Test
    fun `a folder holds its pinned playlists too`() {
        assertEquals(listOf(1L, 2L), foldersOf(listOf(playlist(1, isPinned = true, folder = "Chess"), playlist(2, folder = "Chess"))).single().playlists.map { it.id })
    }

    @Test
    fun `a shelf put in order leaves every other playlist in its place`() {
        assertEquals(listOf(5L, 9L, 3L, 8L, 1L), listOf(1L, 9L, 3L, 8L, 5L).withReordered(listOf(5L, 3L, 1L)))
    }
}
