package com.lhacenmed.sona.feature.scanner

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.VARIOUS_ARTISTS
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumCreditsTest {

    private class Song(val artist: String, val albumArtist: String? = null, val folder: String = "/Music", val album: String = "This Is Acting")

    /** Who each of [songs]' albums is by, in their order. */
    private fun albumArtistsOf(vararg songs: Song): List<String> {
        val tracks = songs.mapIndexed { index, song ->
            Track(
                id = index.toLong(), mediaStoreId = 0, title = "t$index", artist = song.artist, artistId = 0, album = song.album, albumId = 0,
                genre = null, genreId = null, path = "${song.folder}/$index.mp3", folderPath = song.folder, durationMs = 0, trackNumber = null,
                discNumber = null, year = null, dateAddedSeconds = 0, coverArtUri = null, isManuallyScanned = false, isVideo = false,
            )
        }
        val tags = songs.withIndex().mapNotNull { (index, song) -> song.albumArtist?.let { index.toLong() to it } }.toMap()
        val artists = AlbumCredits(tags).albumArtistsOf(tracks)
        return tracks.map { artists.getValue(it.id) }
    }

    @Test
    fun aSongWithAGuest_isOnTheAlbumOfTheRest_taggedOrNot() {
        assertEquals(listOf("Sia", "Sia"), albumArtistsOf(Song("Sia"), Song("Sia & Sean Paul", folder = "/Download")))
        assertEquals(listOf("Sia", "Sia"), albumArtistsOf(Song("Sia", "Sia"), Song("Sia & Sean Paul")))
        assertEquals(listOf("Sia", "Sia"), albumArtistsOf(Song("Sia"), Song("Sia & Sean Paul", "Sia & Sean Paul")))
        assertEquals(listOf("Sia", "Sia"), albumArtistsOf(Song("Sean Paul & Sia"), Song("Sia")))
        assertEquals(listOf("Sia", "Sia"), albumArtistsOf(Song("Sia & Sean Paul"), Song("Sia & Kendrick Lamar")))
    }

    @Test
    fun aTaggedAlbumArtist_isWhoTheAlbumIsBy_whoeverSingsTheSong() {
        assertEquals(listOf("DJ Khaled"), albumArtistsOf(Song("Drake", "DJ Khaled")))
        assertEquals(listOf("Sia"), albumArtistsOf(Song("Sia & Sean Paul", "Sia")))
    }

    @Test
    fun anAlbumTwoArtistsMadeTogether_isByBoth() {
        assertEquals(listOf("A & B", "A & B"), albumArtistsOf(Song("A & B"), Song("A & B")))
    }

    @Test
    fun aFeaturedArtist_isNeverWhoseAlbumItIs() {
        assertEquals(listOf("Sia"), albumArtistsOf(Song("Sia feat. Sean Paul")))
        assertEquals(listOf("Sia"), albumArtistsOf(Song("Sia (feat. Sean Paul)")))
    }

    @Test
    fun twoArtistsAlbumsOfOneTitle_stayTwo() {
        val songs = listOf("Queen", "Queen", "ABBA", "ABBA").map { Song(it, album = "Greatest Hits") }
        assertEquals(listOf("Queen", "Queen", "ABBA", "ABBA"), albumArtistsOf(*songs.toTypedArray()))
        assertEquals(listOf("Queen", "ABBA"), albumArtistsOf(Song("Queen", "Queen", album = "Greatest Hits"), Song("ABBA", album = "Greatest Hits")))
    }

    @Test
    fun aCompilation_isOneAlbum() {
        val songs = listOf("A", "B", "C", "D").map { Song(it, album = "Now 50") }
        assertEquals(List(4) { VARIOUS_ARTISTS }, albumArtistsOf(*songs.toTypedArray()))
        assertEquals(List(2) { VARIOUS_ARTISTS }, albumArtistsOf(Song("A", VARIOUS_ARTISTS, album = "Now 50"), Song("B", album = "Now 50")))
    }

    @Test
    fun aFolderNamedForItsAlbum_isOneAlbum_byWhomMostOfItIs() {
        fun song(artist: String) = Song(artist, folder = "/Music/Hits", album = "Hits")
        assertEquals(List(2) { VARIOUS_ARTISTS }, albumArtistsOf(song("A"), song("B")))
        assertEquals(List(3) { "A" }, albumArtistsOf(song("A"), song("A"), song("B")))
    }
}
