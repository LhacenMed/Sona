package com.lhacenmed.sona.core.data.playlist

import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.model.CollageLayout
import com.lhacenmed.sona.core.model.PlaylistCover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaylistCoversTest {

    private val covers = List(30) { "cover$it" }

    private fun coversOf(cover: PlaylistCover, playlistId: Long = 7) =
        cover.coverArtUris(playlistId, covers, sortedTracks = emptyList(), chosenTrackCoverArtUri = null, trackCoverArtUris = mapOf(1L to "cover1", 2L to "cover2"))

    @Test
    fun aPlaylistsCoversAreItsOwnUntilShuffled() {
        val picked = coversOf(PlaylistCover.Default)
        assertEquals(picked, coversOf(PlaylistCover.Default))
        assertNotEquals(picked, coversOf(PlaylistCover.Default, playlistId = 8))
        // Another layout lays out the same ones; shuffled, there are others.
        assertEquals(picked, coversOf(PlaylistCover.Collage(CollageLayout.GRID)))
        assertNotEquals(picked, coversOf(PlaylistCover.Collage(CollageLayout.STACKED, shuffle = 99)))
    }

    @Test
    fun coversPickedComeFirstInTheirOrder() {
        // 9 has left the playlist: its place is filled as any other.
        val picked = coversOf(PlaylistCover.Collage(CollageLayout.STACKED, trackIds = listOf(2, 9, 1)))
        assertEquals(listOf("cover2", "cover1"), picked.take(2))
        assertEquals(picked.distinct(), picked)
        assertEquals(coversOf(PlaylistCover.Default) - setOf("cover1", "cover2"), picked.drop(2))
    }

    @Test
    fun everyLayoutIsStoredByItsName() {
        CollageLayout.entries.forEach { layout -> assertEquals(PlaylistCoverSource.valueOf(layout.name), PlaylistCover.Collage(layout).source) }
    }
}
