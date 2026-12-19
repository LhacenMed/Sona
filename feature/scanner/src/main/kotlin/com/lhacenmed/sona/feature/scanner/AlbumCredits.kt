package com.lhacenmed.sona.feature.scanner

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.VARIOUS_ARTISTS

/** How many different artists one folder's songs of an album have, at least, for it to be a compilation. */
private const val COMPILATION_ARTISTS = 3

/**
 * Who each song's album is by, which with its title is what tells one album from another.
 *
 * A song's own artist cannot say: "Cheap Thrills" by "Sia & Sean Paul" is on the same "This Is Acting" as the songs by "Sia"
 * alone. Its file's album artist does, where it has one - but files of one album often disagree, some tagged and some not.
 * So the songs of one album title are read together:
 *
 * - Songs sharing an artist are one album, by the artists every one of them has: "Sia". Two artists' "Greatest Hits" share
 *   none, and stay two albums.
 * - Songs whose files do not say, sharing no artist, are still one album where their folder is that album's, or holds mostly
 *   one song by each of several artists: a compilation, by [VARIOUS_ARTISTS] unless most of it is by one.
 *
 * Artists are told apart here whether or not the library separates them, so that setting never changes what an album is.
 *
 * @param albumArtists the album artist each song's file names, by the song's id.
 */
internal class AlbumCredits(private val albumArtists: Map<Long, String>) {

    private val credits = ArtistCredits(separatesArtists = true)

    /** The songs of one album, by [artist]. */
    private class AlbumSongs(val artist: String, val tracks: List<Track>, val isTagged: Boolean)

    /** Who the album of each of [tracks] is by, by the track's id. */
    fun albumArtistsOf(tracks: List<Track>): Map<Long, String> = buildMap {
        tracks.groupBy { nameKey(it.album) }.forEach { (titleKey, songs) ->
            withCompilations(byArtist(songs), titleKey).forEach { album -> album.tracks.forEach { put(it.id, album.artist) } }
        }
    }

    /** [songs] of one title, parted by artist: the one on most of them takes every song it is on, then the next of what is left. */
    private fun byArtist(songs: List<Track>): List<AlbumSongs> {
        val artistsById = songs.associate { it.id to credits.artistsOf(albumCreditOf(it)).map(::nameKey) }
        val albums = mutableListOf<AlbumSongs>()
        var left = songs
        while (left.isNotEmpty()) {
            // A tag saying whose album it is counts before a song's own credit, and the artist named first before a guest.
            val taggedCounts = left.filter { it.id in albumArtists }.flatMap { artistsById.getValue(it.id) }.groupingBy { it }.eachCount()
            val counts = left.flatMap { artistsById.getValue(it.id) }.groupingBy { it }.eachCount()
            val leadCounts = left.groupingBy { artistsById.getValue(it.id).first() }.eachCount()
            val artist = counts.keys.minWith(
                compareByDescending<String> { taggedCounts[it] ?: 0 }
                    .thenByDescending { counts.getValue(it) }
                    .thenByDescending { leadCounts[it] ?: 0 }
                    .thenBy { it },
            )
            val (its, others) = left.partition { artist in artistsById.getValue(it.id) }
            albums += AlbumSongs(sharedCreditOf(its, artist), its, isTagged = its.any { it.id in albumArtists })
            left = others
        }
        return albums
    }

    /** [albums] of the title [titleKey], those that are one compilation, or one folder's album, made one. */
    private fun withCompilations(albums: List<AlbumSongs>, titleKey: String): List<AlbumSongs> {
        if (albums.size < 2) return albums
        val result = albums.toMutableList()
        for (folder in albums.flatMap { it.tracks }.mapTo(LinkedHashSet()) { it.folderPath }) {
            val loose = result.filter { album -> !album.isTagged && album.tracks.all { it.folderPath == folder } }
            if (loose.isEmpty()) continue
            val looseTracks = loose.flatMap { it.tracks }
            val isAlbumFolder = nameKey(folder.substringAfterLast('/')) == titleKey
            val tagged = result.filter { album -> album.isTagged && album.tracks.any { it.folderPath == folder } }.singleOrNull()
            val merged = when {
                tagged != null && (isAlbumFolder || nameKey(tagged.artist) == nameKey(VARIOUS_ARTISTS)) ->
                    AlbumSongs(tagged.artist, tagged.tracks + looseTracks, isTagged = true)
                loose.size > 1 && (isAlbumFolder || loose.size >= COMPILATION_ARTISTS && loose.size * 2 > looseTracks.size) -> {
                    val largest = loose.maxBy { it.tracks.size }
                    val artist = if (largest.tracks.size * 2 > looseTracks.size) largest.artist else VARIOUS_ARTISTS
                    AlbumSongs(artist, looseTracks, isTagged = false)
                }
                else -> continue
            }
            result -= loose.toSet()
            if (tagged != null && merged.isTagged) result -= tagged
            result += merged
        }
        return result
    }

    /** The artists every one of [songs] has, as a credit naming just them does - [artist], whom they all have, where none does. */
    private fun sharedCreditOf(songs: List<Track>, artist: String): String {
        // A guest is on a song, never whose album it is.
        val songCredits = songs.map { song -> albumArtists[song.id] ?: credits.withoutGuests(song.artist) }
        val keys = songCredits.map { credit -> credits.artistsOf(credit).mapTo(LinkedHashSet(), ::nameKey) }
        val shared = keys.reduce { all, next -> all.intersect(next).toCollection(LinkedHashSet()) }
        val named = songCredits.filterIndexed { index, _ -> shared.isNotEmpty() && keys[index] == shared }
        return if (named.isNotEmpty()) {
            commonest(named)
        } else {
            commonest(songs.flatMap { credits.artistsOf(albumCreditOf(it)) }.filter { nameKey(it) == artist })
        }
    }

    private fun albumCreditOf(track: Track): String = albumArtists[track.id] ?: track.artist
}
