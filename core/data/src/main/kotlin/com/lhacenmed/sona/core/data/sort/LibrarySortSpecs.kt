package com.lhacenmed.sona.core.data.sort

import com.lhacenmed.sona.core.common.sort.NumberSection
import com.lhacenmed.sona.core.common.sort.SortField
import com.lhacenmed.sona.core.common.sort.durationSection
import com.lhacenmed.sona.core.common.sort.monthOfEpochMillisSection
import com.lhacenmed.sona.core.common.sort.monthOfEpochSecondsSection
import com.lhacenmed.sona.core.database.dao.PlaylistWithCount
import com.lhacenmed.sona.core.model.Album
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.core.model.CollectionStats
import com.lhacenmed.sona.core.model.Download
import com.lhacenmed.sona.core.model.Folder
import com.lhacenmed.sona.core.model.Genre
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import com.lhacenmed.sona.core.model.sort.SortCriterion
import com.lhacenmed.sona.core.model.sort.SortDirection
import com.lhacenmed.sona.core.model.sort.SortOrder
import com.lhacenmed.sona.core.model.sort.SortableList

/**
 * A track as a list holds it: where the user dragged it to - null until a collection is arranged, or
 * when the track joined it since - when it joined: a playlist, when it was added to it; any other
 * list, when its file joined the library - and how much it is liked, as Your top ranks it.
 */
internal data class ListEntry(
    val track: Track,
    val addedAt: Long = track.dateAddedSeconds,
    val position: Int? = null,
    val liking: Double = 0.0,
)

/**
 * What every sortable list can be sorted by.
 *
 * Only what makes sense for the list is offered: an artist's tracks all share one artist, so that list
 * has no "Artist"; an album's tracks have a real order of their own, so that list has "Track number";
 * only a playlist has a second date - when a track joined it. Every collection's tracks can be put in
 * an order of the user's own by dragging, so each of those lists offers Custom too. Every list offers
 * Name, Duration, Date added and Top: a collection's are what its tracks add up to - see
 * [CollectionStats].
 *
 * Every ordering ends in a name or the album's own order, so items that tie on what was chosen - two
 * albums from one year - still come out in one defined order rather than in whatever order the
 * database returned them.
 */
internal object LibrarySortSpecs {

    private val nameAscending = SortOrder(SortCriterion.NAME, SortDirection.ASCENDING)

    // region Tracks

    private val downloadTitle = SortField.Name<Download>({ it.title ?: it.url })
    private val trackTitle = SortField.Name<Track>({ it.title })
    private val trackArtist = SortField.Name<Track>({ it.artist }, { it.artist == UnknownNames.ARTIST })
    private val trackAlbum = SortField.Name<Track>({ it.album }, { it.album == UnknownNames.ALBUM })
    private val trackYear = SortField.Number<Track>(NumberSection) { it.year?.toLong() }
    private val trackDuration = SortField.Number<Track>(::durationSection) { it.durationMs }
    private val trackDateAdded = SortField.Number<Track>(::monthOfEpochSecondsSection) { it.dateAddedSeconds }
    private val trackDisc = SortField.Number<Track> { it.discNumber?.toLong() }
    private val trackNumber = SortField.Number<Track> { it.trackNumber?.toLong() }

    /** The order an album plays in, which is also how tracks grouped under one album stay in order. */
    private val trackAlbumOrder: List<SortField<Track>> = listOf(trackDisc, trackNumber, trackTitle)

    private val tracksByTitle: List<SortField<Track>> = listOf(trackTitle)
    private val tracksByArtist: List<SortField<Track>> = listOf(trackArtist, trackAlbum) + trackAlbumOrder
    private val tracksByAlbum: List<SortField<Track>> = listOf(trackAlbum) + trackAlbumOrder
    private val tracksByYear: List<SortField<Track>> = listOf(trackYear, trackAlbum) + trackAlbumOrder
    private val tracksByDuration: List<SortField<Track>> = listOf(trackDuration, trackTitle)
    private val tracksByDateAdded: List<SortField<Track>> = listOf(trackDateAdded, trackTitle)

    /** Most liked first once reversed, ties by title. */
    private val entriesByLiking: List<SortField<ListEntry>> = listOf(byLiking<ListEntry> { it.liking }) + tracksByTitle.ofEntry()

    /** How every collection's tracks are arranged by hand - see [Arrangement]. */
    private val entryArrangement = Arrangement<ListEntry>(position = { it.position }, addedAt = { it.addedAt })

    val tracks = SortSpec(
        list = SortableList.TRACKS,
        default = SortOrder(SortCriterion.DATE_ADDED, SortDirection.DESCENDING),
        orderings = mapOf(
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.ARTIST to tracksByArtist.ofEntry(),
            SortCriterion.ALBUM to tracksByAlbum.ofEntry(),
            SortCriterion.YEAR to tracksByYear.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE_ADDED to tracksByDateAdded.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
    )

    /** The Videos tab: named, timed and dated as tracks are - a video has no album, year or track number. */
    val videos = SortSpec(
        list = SortableList.VIDEOS,
        default = SortOrder(SortCriterion.DATE_ADDED, SortDirection.DESCENDING),
        orderings = mapOf(
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE_ADDED to tracksByDateAdded.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
    )

    val channelVideos = SortSpec(
        list = SortableList.CHANNEL_VIDEOS,
        default = SortOrder(SortCriterion.DATE_ADDED, SortDirection.DESCENDING),
        orderings = mapOf(
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE_ADDED to tracksByDateAdded.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
        arrangement = entryArrangement,
    )

    val albumTracks = SortSpec(
        list = SortableList.ALBUM_TRACKS,
        default = SortOrder(SortCriterion.TRACK_NUMBER, SortDirection.ASCENDING),
        orderings = mapOf(
            SortCriterion.TRACK_NUMBER to trackAlbumOrder.ofEntry(),
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE_ADDED to tracksByDateAdded.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
        arrangement = entryArrangement,
    )

    val artistTracks = SortSpec(
        list = SortableList.ARTIST_TRACKS,
        default = nameAscending,
        orderings = mapOf(
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.ALBUM to tracksByAlbum.ofEntry(),
            SortCriterion.YEAR to tracksByYear.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE_ADDED to tracksByDateAdded.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
        arrangement = entryArrangement,
    )

    val genreTracks = SortSpec(
        list = SortableList.GENRE_TRACKS,
        default = nameAscending,
        orderings = mapOf(
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.ARTIST to tracksByArtist.ofEntry(),
            SortCriterion.ALBUM to tracksByAlbum.ofEntry(),
            SortCriterion.YEAR to tracksByYear.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE_ADDED to tracksByDateAdded.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
        arrangement = entryArrangement,
    )

    val folderTracks = SortSpec(
        list = SortableList.FOLDER_TRACKS,
        default = nameAscending,
        orderings = mapOf(
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.ARTIST to tracksByArtist.ofEntry(),
            SortCriterion.ALBUM to tracksByAlbum.ofEntry(),
            SortCriterion.YEAR to tracksByYear.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE_ADDED to tracksByDateAdded.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
        arrangement = entryArrangement,
    )

    /**
     * A playlist's tracks. "Date" is the track's own - when its file joined the library - and "Date
     * added" is when it joined this playlist, which is the reading that name has everywhere: when the
     * item joined the list it is shown in.
     */
    val playlistTracks = SortSpec(
        list = SortableList.PLAYLIST_TRACKS,
        default = SortOrder(SortCriterion.DATE_ADDED, SortDirection.DESCENDING),
        orderings = mapOf(
            SortCriterion.NAME to tracksByTitle.ofEntry(),
            SortCriterion.ARTIST to tracksByArtist.ofEntry(),
            SortCriterion.ALBUM to tracksByAlbum.ofEntry(),
            SortCriterion.DURATION to tracksByDuration.ofEntry(),
            SortCriterion.DATE to tracksByDateAdded.ofEntry(),
            SortCriterion.DATE_ADDED to
                listOf(SortField.Number<ListEntry>(::monthOfEpochMillisSection) { it.addedAt }) + tracksByTitle.ofEntry(),
            SortCriterion.TOP to entriesByLiking,
        ),
        arrangement = entryArrangement,
    )

    /**
     * What is downloaded of one playlist or channel: as published - the order it was asked for in, which a download keeps
     * however late it is over - or as a list of tracks is.
     */
    val downloads = SortSpec(
        list = SortableList.DOWNLOADS,
        default = SortOrder(SortCriterion.PLAYLIST_ORDER, SortDirection.ASCENDING),
        orderings = mapOf(
            SortCriterion.PLAYLIST_ORDER to listOf(SortField.Number<Download> { it.createdAt }),
            SortCriterion.NAME to listOf(downloadTitle),
            SortCriterion.DURATION to listOf(SortField.Number<Download> { it.durationSeconds }, downloadTitle),
        ),
    )

    /** How a playlist made of downloads is sorted until the user says otherwise: each was added when it was asked for, in its order. */
    val AsPublished = SortOrder(SortCriterion.DATE_ADDED, SortDirection.ASCENDING)

    /** The same track orderings, read through the entry that holds the track. */
    private fun List<SortField<Track>>.ofEntry(): List<SortField<ListEntry>> = map { field ->
        when (field) {
            is SortField.Name -> SortField.Name<ListEntry>(
                { entry -> field.read(entry.track) },
                { entry -> field.isPlaceholder(entry.track) },
            )
            is SortField.Number -> SortField.Number<ListEntry>(field.section) { entry -> field.read(entry.track) }
        }
    }

    // endregion

    // region Collections

    /** What a collection's tracks add up to, as each orders a list of collections - see [CollectionStats]. */
    private fun <T> byDuration(stats: (T) -> CollectionStats) = SortField.Number<T>(::durationSection) { stats(it).durationMs }
    private fun <T> byDateAdded(stats: (T) -> CollectionStats) =
        SortField.Number<T>(::monthOfEpochSecondsSection) { stats(it).dateAddedSeconds }
    private fun <T> byCollectionLiking(stats: (T) -> CollectionStats) = byLiking<T> { stats(it).liking }

    /** How much each is liked - a fraction, read in millionths as sort fields compare whole numbers. No sections: it has no unit. */
    private fun <T> byLiking(liking: (T) -> Double) = SortField.Number<T> { (liking(it) * 1_000_000).toLong() }

    private val albumTitle = SortField.Name<Album>({ it.title }, { it.title == UnknownNames.ALBUM })

    val albums = SortSpec(
        list = SortableList.ALBUMS,
        default = nameAscending,
        orderings = mapOf(
            SortCriterion.NAME to listOf(albumTitle),
            SortCriterion.ARTIST to listOf(
                SortField.Name<Album>({ it.artistName }, { it.artistName == UnknownNames.ARTIST }),
                SortField.Number { it.year?.toLong() },
                albumTitle,
            ),
            SortCriterion.YEAR to listOf(SortField.Number<Album>(NumberSection) { it.year?.toLong() }, albumTitle),
            SortCriterion.TRACK_COUNT to
                listOf(SortField.Number<Album>(NumberSection) { it.trackCount.toLong() }, albumTitle),
            SortCriterion.DURATION to listOf(byDuration(Album::stats), albumTitle),
            SortCriterion.DATE_ADDED to
                listOf(SortField.Number<Album>(::monthOfEpochSecondsSection) { it.dateAddedSeconds }, albumTitle),
            SortCriterion.TOP to listOf(byCollectionLiking(Album::stats), albumTitle),
        ),
    )

    private val artistName = SortField.Name<Artist>({ it.name }, { it.name == UnknownNames.ARTIST })

    val artists = SortSpec(
        list = SortableList.ARTISTS,
        default = nameAscending,
        orderings = mapOf(
            SortCriterion.NAME to listOf(artistName),
            SortCriterion.ALBUM_COUNT to
                listOf(SortField.Number<Artist>(NumberSection) { it.albumCount.toLong() }, artistName),
            SortCriterion.TRACK_COUNT to
                listOf(SortField.Number<Artist>(NumberSection) { it.trackCount.toLong() }, artistName),
            SortCriterion.DURATION to listOf(byDuration(Artist::stats), artistName),
            SortCriterion.DATE_ADDED to listOf(byDateAdded(Artist::stats), artistName),
            SortCriterion.TOP to listOf(byCollectionLiking(Artist::stats), artistName),
        ),
    )

    private val genreName = SortField.Name<Genre>({ it.name }, { it.name == UnknownNames.GENRE })

    val genres = SortSpec(
        list = SortableList.GENRES,
        default = nameAscending,
        orderings = mapOf(
            SortCriterion.NAME to listOf(genreName),
            SortCriterion.TRACK_COUNT to
                listOf(SortField.Number<Genre>(NumberSection) { it.trackCount.toLong() }, genreName),
            SortCriterion.DURATION to listOf(byDuration(Genre::stats), genreName),
            SortCriterion.DATE_ADDED to listOf(byDateAdded(Genre::stats), genreName),
            SortCriterion.TOP to listOf(byCollectionLiking(Genre::stats), genreName),
        ),
    )

    private val folderName = SortField.Name<Folder>({ it.name })

    /** Every folder - of music and of videos alike, which are sorted one way wherever they are listed. */
    val folders = SortSpec(
        list = SortableList.FOLDERS,
        default = nameAscending,
        orderings = mapOf(
            SortCriterion.NAME to listOf(folderName),
            SortCriterion.TRACK_COUNT to
                listOf(SortField.Number<Folder>(NumberSection) { it.trackCount.toLong() }, folderName),
            SortCriterion.DURATION to listOf(byDuration(Folder::stats), folderName),
            SortCriterion.DATE_ADDED to listOf(byDateAdded(Folder::stats), folderName),
            SortCriterion.TOP to listOf(byCollectionLiking(Folder::stats), folderName),
        ),
    )

    private val playlistName = SortField.Name<PlaylistWithCount>({ it.name })

    /**
     * "Date" is when the playlist last changed - made, renamed, or its tracks added, removed or moved - and
     * "Date added" when it was made. Custom is the order they were dragged into, one made since placed by when it was made.
     */
    val playlists = SortSpec(
        list = SortableList.PLAYLISTS,
        default = SortOrder(SortCriterion.DATE, SortDirection.DESCENDING),
        arrangement = Arrangement(position = { it.position }, addedAt = { it.createdAt }),
        orderings = mapOf(
            SortCriterion.NAME to listOf(playlistName),
            SortCriterion.TRACK_COUNT to
                listOf(SortField.Number<PlaylistWithCount>(NumberSection) { it.trackCount.toLong() }, playlistName),
            SortCriterion.DATE to
                listOf(SortField.Number<PlaylistWithCount>(::monthOfEpochMillisSection) { it.modifiedAt }, playlistName),
            SortCriterion.DURATION to
                listOf(SortField.Number<PlaylistWithCount>(::durationSection) { it.durationMs }, playlistName),
            SortCriterion.DATE_ADDED to
                listOf(SortField.Number<PlaylistWithCount>(::monthOfEpochMillisSection) { it.createdAt }, playlistName),
        ),
    )

    // endregion

    fun of(list: SortableList): SortSpec<*> = when (list) {
        SortableList.TRACKS -> tracks
        SortableList.ALBUMS -> albums
        SortableList.ARTISTS -> artists
        SortableList.GENRES -> genres
        SortableList.FOLDERS -> folders
        SortableList.VIDEOS -> videos
        SortableList.PLAYLISTS -> playlists
        SortableList.ALBUM_TRACKS -> albumTracks
        SortableList.ARTIST_TRACKS -> artistTracks
        SortableList.GENRE_TRACKS -> genreTracks
        SortableList.FOLDER_TRACKS -> folderTracks
        SortableList.PLAYLIST_TRACKS -> playlistTracks
        SortableList.CHANNEL_VIDEOS -> channelVideos
        SortableList.DOWNLOADS -> downloads
    }
}
