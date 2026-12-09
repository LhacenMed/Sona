package com.lhacenmed.sona.feature.library.options

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.common.format.formatDuration
import com.lhacenmed.sona.core.designsystem.component.InfoSeparator
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.designsystem.component.videoFacts
import com.lhacenmed.sona.core.model.Album
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.core.model.Folder
import com.lhacenmed.sona.core.model.Genre
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.playbackParent
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.countLabel
import com.lhacenmed.sona.feature.library.itemCountLabel
import com.lhacenmed.sona.feature.library.mediaCountLabel
import com.lhacenmed.sona.feature.library.options.OptionsAction.ADD_COLLECTIONS
import com.lhacenmed.sona.feature.library.options.OptionsAction.ADD_TO_PRIVATE
import com.lhacenmed.sona.feature.library.options.OptionsAction.ADD_TRACKS
import com.lhacenmed.sona.feature.library.options.OptionsAction.ALBUM_DETAILS
import com.lhacenmed.sona.feature.library.options.OptionsAction.ARTIST_DETAILS
import com.lhacenmed.sona.feature.library.options.OptionsAction.AUTO_TAG
import com.lhacenmed.sona.feature.library.options.OptionsAction.DELETE
import com.lhacenmed.sona.feature.library.options.OptionsAction.DELETE_FROM_DEVICE
import com.lhacenmed.sona.feature.library.options.OptionsAction.EDIT
import com.lhacenmed.sona.feature.library.options.OptionsAction.EDIT_TAGS
import com.lhacenmed.sona.feature.library.options.OptionsAction.EXCLUDE
import com.lhacenmed.sona.feature.library.options.OptionsAction.EXPORT
import com.lhacenmed.sona.feature.library.options.OptionsAction.IMPORT
import com.lhacenmed.sona.feature.library.options.OptionsAction.MARK_UNWATCHED
import com.lhacenmed.sona.feature.library.options.OptionsAction.MARK_WATCHED
import com.lhacenmed.sona.feature.library.options.OptionsAction.PIN
import com.lhacenmed.sona.feature.library.options.OptionsAction.PLAY
import com.lhacenmed.sona.feature.library.options.OptionsAction.PLAYLIST_ADD
import com.lhacenmed.sona.feature.library.options.OptionsAction.KEEP_OUT_OF_SHUFFLE
import com.lhacenmed.sona.feature.library.options.OptionsAction.LET_INTO_SHUFFLE
import com.lhacenmed.sona.feature.library.options.OptionsAction.PLAY_LESS
import com.lhacenmed.sona.feature.library.options.OptionsAction.PLAY_MORE
import com.lhacenmed.sona.feature.library.options.OptionsAction.PLAY_NEXT
import com.lhacenmed.sona.feature.library.options.OptionsAction.QUEUE_ADD
import com.lhacenmed.sona.feature.library.options.OptionsAction.SHARE
import com.lhacenmed.sona.feature.library.options.OptionsAction.SHUFFLE
import com.lhacenmed.sona.feature.library.options.OptionsAction.SONG_PROPERTIES
import com.lhacenmed.sona.feature.library.options.OptionsAction.UNPIN
import com.lhacenmed.sona.feature.library.options.OptionsAction.VIEW_DETAILS
import com.lhacenmed.sona.feature.library.options.OptionsAction.BROWSE_FOLDER
import com.lhacenmed.sona.feature.library.selection.SelectionKey
import com.lhacenmed.sona.feature.library.trackCountLabel

/**
 * What an options sheet is showing options for, and where it was opened from - Auxio's `Menu.ForSong`,
 * `ForAlbum`, `ForArtist`, `ForGenre` and `ForPlaylist`.
 *
 * The context defaults to [TrackOptionsContext.LIST] and its siblings: the plain, most-permissive menu
 * a row reaches when nothing about where it sits narrows the choices further.
 */
sealed interface OptionsTarget {
    /**
     * [queueSource] and [queueParent] are the list [track] was opened from and what it plays as -
     * a bare list and no parent for a track with no list around it. Playing this track plays this
     * list from here, the same as tapping the row does; Play next, Add to queue and Add to playlist
     * only ever touch [track] itself, whatever list it came from.
     *
     * [removableFrom] is the list the track is listed in, when it was opened from one it can be removed
     * from - a playlist, or a listening history.
     */
    data class ForTrack(
        val track: Track,
        val context: TrackOptionsContext = TrackOptionsContext.LIST,
        val queueSource: List<Track> = listOf(track),
        val queueParent: PlaybackParent? = null,
        val removableFrom: RemovableTrackList? = null,
    ) : OptionsTarget

    data class ForAlbum(
        val album: Album,
        val context: AlbumOptionsContext = AlbumOptionsContext.LIST,
    ) : OptionsTarget

    data class ForArtist(
        val artist: Artist,
        val context: ArtistOptionsContext = ArtistOptionsContext.LIST,
    ) : OptionsTarget

    data class ForGenre(
        val genre: Genre,
        val context: GenreOptionsContext = GenreOptionsContext.LIST,
    ) : OptionsTarget

    data class ForPlaylist(
        val playlist: Playlist,
        val context: PlaylistOptionsContext = PlaylistOptionsContext.LIST,
    ) : OptionsTarget

    /** A folder - Sona's own, as Auxio has no folders: a collection like an album, that can also be excluded. */
    data class ForFolder(
        val folder: Folder,
        val context: FolderOptionsContext = FolderOptionsContext.LIST,
    ) : OptionsTarget

    /**
     * A selection, as the tracks it stands for, in the order their rows were selected - Auxio's
     * `Menu.ForSelection` - and as the rows themselves, [keys], which favoriting it favorites each its own way. The
     * [playlists] among them are what pinning or deleting it pins or deletes.
     */
    data class ForSelection(
        val tracks: List<Track>,
        val keys: List<SelectionKey>,
        val playlists: List<Playlist> = emptyList(),
    ) : OptionsTarget
}

/**
 * What a collection offers - one list each, which is both its row's options sheet and its own screen's
 * menu, so the two can never drift apart. Its own screen leaves out View, which would only open the
 * screen already showing, as Auxio's `detail_*` menus do. What only some of them offer - marking videos watched,
 * pinning, the Private Folder - is listed wherever it can apply, and [actions] keeps it where it does: a selection of
 * one offers what that one's own sheet does.
 *
 * A collection is never shared as a whole: sharing is for tracks, one at a time or a selection of them.
 *
 * Deleting from the device comes last wherever it is offered, as the one action that cannot be taken
 * back. A playlist does not offer it: its Delete is for the playlist, and its tracks' files are the
 * library's, not the playlist's.
 */
private val AlbumActions = listOf(
    PLAY, SHUFFLE, VIEW_DETAILS, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, ARTIST_DETAILS, AUTO_TAG, EXPORT, ADD_TO_PRIVATE, DELETE_FROM_DEVICE,
)
private val ArtistActions =
    listOf(PLAY, SHUFFLE, VIEW_DETAILS, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, AUTO_TAG, EXPORT, ADD_TO_PRIVATE, DELETE_FROM_DEVICE)
private val GenreActions =
    listOf(PLAY, SHUFFLE, VIEW_DETAILS, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, AUTO_TAG, EXPORT, ADD_TO_PRIVATE, DELETE_FROM_DEVICE)
private val PlaylistActions = listOf(
    PLAY, SHUFFLE, VIEW_DETAILS, PLAY_NEXT, QUEUE_ADD, MARK_WATCHED, ADD_TRACKS, ADD_COLLECTIONS, EDIT, PIN, AUTO_TAG, IMPORT, EXPORT, DELETE,
)
/**
 * What a video offers, wherever it was opened from: it is on no album and credited to no artist of the library's, and -
 * played for its sound, seldom a song - has no tags to edit.
 */
private val VideoActions = listOf(PLAY, SHUFFLE, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, MARK_WATCHED, SONG_PROPERTIES, EDIT_TAGS, SHARE)
private val FolderActions = listOf(
    PLAY, SHUFFLE, VIEW_DETAILS, BROWSE_FOLDER, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, MARK_WATCHED, AUTO_TAG, EXPORT, EXCLUDE, ADD_TO_PRIVATE,
    DELETE_FROM_DEVICE,
)

/**
 * Whether playing [this] whole starts a video, where the row alone says: a video, a video folder, a playlist of videos alone.
 * Albums, artists and genres are music's. Null for a playlist of both - its order, and what of it was watched, say - see
 * [OptionsActionsViewModel.startsWithVideo].
 */
internal val OptionsTarget.startsWithVideo: Boolean?
    get() = when (this) {
        is OptionsTarget.ForTrack -> track.isVideo
        is OptionsTarget.ForFolder -> folder.isVideo
        is OptionsTarget.ForAlbum, is OptionsTarget.ForArtist, is OptionsTarget.ForGenre, is OptionsTarget.ForSelection -> false
        is OptionsTarget.ForPlaylist -> when (playlist.videoCount) {
            0 -> false
            playlist.trackCount -> true
            else -> null
        }
    }

/** What [this] plays as - null for a selection, which Auxio plays from no collection at all. */
internal val OptionsTarget.playbackParent: PlaybackParent?
    get() = when (this) {
        is OptionsTarget.ForTrack -> queueParent
        is OptionsTarget.ForAlbum -> PlaybackParent.Album(album.id)
        is OptionsTarget.ForArtist -> PlaybackParent.Artist(artist.id)
        is OptionsTarget.ForGenre -> PlaybackParent.Genre(genre.id)
        is OptionsTarget.ForPlaylist -> PlaybackParent.Playlist(playlist.id)
        is OptionsTarget.ForFolder -> folder.playbackParent
        is OptionsTarget.ForSelection -> null
    }

/**
 * The rows an options sheet or a collection's menu lists, top to bottom - Auxio's inflated menu XML, chosen by
 * target and context. Favoriting is the heart in the sheet's header rather than a row - see [OptionsSheet].
 *
 * What is listed only where it applies - one rule each, for a row's sheet and a selection's alike:
 * - going into the Private Folder, only while [offersAddToPrivate]: until it is set up, from past the end of Settings,
 *   nothing in the library gives it away;
 * - marking watched, only where [videoIds] - its videos - are any, and unwatched once every one is among [watchedVideoIds];
 * - pinning, only where it holds playlists the user made - see [userPlaylists] - and unpinning once every one is pinned;
 * - letting a song back into shuffle in place of keeping it out, once it is among [keptOutOfShuffle].
 */
fun OptionsTarget.actions(
    offersAddToPrivate: Boolean,
    videoIds: List<Long>,
    watchedVideoIds: Set<Long>,
    keptOutOfShuffle: Set<Long>,
): List<OptionsAction> =
    collectionActions().mapNotNull { action ->
        when (action) {
            MARK_WATCHED -> when {
                videoIds.isEmpty() -> null
                videoIds.all { it in watchedVideoIds } -> MARK_UNWATCHED
                else -> MARK_WATCHED
            }
            PIN -> userPlaylists.takeIf { it.isNotEmpty() }?.let { playlists -> if (playlists.all { it.isPinned }) UNPIN else PIN }
            ADD_TO_PRIVATE -> action.takeIf { offersAddToPrivate }
            KEEP_OUT_OF_SHUFFLE -> if ((this as OptionsTarget.ForTrack).track.id in keptOutOfShuffle) LET_INTO_SHUFFLE else action
            else -> action
        }
    }

/** The videos [this] stands for where that is known without reading its tracks - a track's, a selection's - see [OptionsActionsViewModel.videoIdsOf]. */
internal val OptionsTarget.videoIds: List<Long>
    get() = when (this) {
        is OptionsTarget.ForTrack -> listOf(track).filter { it.isVideo }.map { it.id }
        is OptionsTarget.ForSelection -> tracks.filter { it.isVideo }.map { it.id }
        else -> emptyList()
    }

/** The playlists the user made that [this] is - or, a selection, holds: what pinning it pins, and deleting it deletes. Never Favorites. */
internal val OptionsTarget.userPlaylists: List<Playlist>
    get() = when (this) {
        is OptionsTarget.ForPlaylist -> listOf(playlist)
        is OptionsTarget.ForSelection -> playlists
        else -> emptyList()
    }.filterNot { it.isBuiltIn }

private fun OptionsTarget.collectionActions(): List<OptionsAction> = when (this) {
    is OptionsTarget.ForTrack -> if (track.isVideo) {
        VideoActions
    } else {
        when (context) {
            TrackOptionsContext.LIST ->
                listOf(PLAY, SHUFFLE, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, ARTIST_DETAILS, ALBUM_DETAILS, SONG_PROPERTIES, EDIT_TAGS, SHARE)
            TrackOptionsContext.FROM_ALBUM ->
                listOf(PLAY, SHUFFLE, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, ARTIST_DETAILS, SONG_PROPERTIES, EDIT_TAGS, SHARE)
            TrackOptionsContext.FROM_ARTIST ->
                listOf(PLAY, SHUFFLE, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, ALBUM_DETAILS, SONG_PROPERTIES, EDIT_TAGS, SHARE)
        } + listOf(PLAY_MORE, PLAY_LESS, KEEP_OUT_OF_SHUFFLE)
    } + listOfNotNull(removableFrom?.removeAction, ADD_TO_PRIVATE, DELETE_FROM_DEVICE)

    is OptionsTarget.ForAlbum -> when (context) {
        AlbumOptionsContext.LIST -> AlbumActions
        AlbumOptionsContext.FROM_ARTIST -> AlbumActions - ARTIST_DETAILS
        AlbumOptionsContext.FROM_DETAIL -> AlbumActions - VIEW_DETAILS
    }

    is OptionsTarget.ForArtist -> when (context) {
        ArtistOptionsContext.LIST -> ArtistActions
        ArtistOptionsContext.FROM_DETAIL -> ArtistActions - VIEW_DETAILS
    }

    is OptionsTarget.ForGenre -> when (context) {
        GenreOptionsContext.LIST -> GenreActions
        GenreOptionsContext.FROM_DETAIL -> GenreActions - VIEW_DETAILS
    }

    is OptionsTarget.ForPlaylist -> when (context) {
        PlaylistOptionsContext.LIST -> PlaylistActions
        PlaylistOptionsContext.FROM_DETAIL -> PlaylistActions - VIEW_DETAILS
    }

    is OptionsTarget.ForFolder -> when (context) {
        FolderOptionsContext.LIST -> FolderActions
        FolderOptionsContext.FROM_DETAIL -> FolderActions - VIEW_DETAILS
    }

    // What one of its rows offers: sharing for tracks, never a collection whole; and
    // playlists' tracks' files are the library's, as a single playlist's are - nothing here moves or deletes them, the
    // playlists themselves deleted instead.
    is OptionsTarget.ForSelection -> {
        val holdsPlaylists = keys.any { it is SelectionKey.Playlist }
        listOf(PLAY, SHUFFLE, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, MARK_WATCHED, PIN) +
            listOfNotNull(AUTO_TAG, SHARE.takeIf { keys.all { it is SelectionKey.Track } }) +
            if (holdsPlaylists) listOfNotNull(DELETE.takeIf { userPlaylists.isNotEmpty() }) else listOf(ADD_TO_PRIVATE, DELETE_FROM_DEVICE)
    }
}

/**
 * The actions listed but not clickable - Auxio's `getDisabledItemIds`: an artist or a playlist with no
 * tracks yet cannot be played, queued or exported, though it is still worth seeing and still worth
 * editing or deleting. A track, an album and a genre are never disabled this way.
 *
 * Favorites, which Auxio has no counterpart for, can never be deleted - the rule the
 * playlists screen's selection bar already keeps.
 */
fun OptionsTarget.disabledActions(): Set<OptionsAction> = when (this) {
    is OptionsTarget.ForArtist -> if (artist.trackCount == 0) {
        setOf(PLAY, SHUFFLE, PLAY_NEXT, QUEUE_ADD, PLAYLIST_ADD, AUTO_TAG, EXPORT, ADD_TO_PRIVATE, DELETE_FROM_DEVICE)
    } else {
        emptySet()
    }

    is OptionsTarget.ForPlaylist -> buildSet {
        if (playlist.isBuiltIn) add(DELETE)
        if (playlist.trackCount == 0) addAll(listOf(PLAY, SHUFFLE, PLAY_NEXT, QUEUE_ADD, EXPORT))
        // Tags are found for music alone, as for a selection: a playlist holding a video - or nothing - has none to find.
        if (playlist.trackCount == 0 || playlist.videoCount > 0) add(AUTO_TAG)
    }

    // Videos are played for their sound, and are seldom songs to have tags found for.
    is OptionsTarget.ForFolder -> if (folder.isVideo) setOf(AUTO_TAG) else emptySet()
    // Tags are found for music alone: a selection holding any video is no selection to tag.
    is OptionsTarget.ForSelection -> if (tracks.any { it.isVideo }) setOf(AUTO_TAG) else emptySet()

    is OptionsTarget.ForTrack,
    is OptionsTarget.ForAlbum,
    is OptionsTarget.ForGenre,
    -> emptySet()
}

/** What kind of thing the sheet is showing options for - Auxio's `lbl_song`/`lbl_album`/etc, over the name. */
@Composable
fun OptionsTarget.typeLabel(): String = stringResource(
    when (this) {
        is OptionsTarget.ForTrack -> if (track.isVideo) R.string.options_type_video else R.string.options_type_track
        is OptionsTarget.ForAlbum -> R.string.options_type_album
        is OptionsTarget.ForArtist -> R.string.options_type_artist
        is OptionsTarget.ForGenre -> R.string.options_type_genre
        is OptionsTarget.ForPlaylist -> R.string.options_type_playlist
        is OptionsTarget.ForFolder -> R.string.options_type_folder
        is OptionsTarget.ForSelection -> R.string.options_type_selection
    },
)

/**
 * Whether pressing the sheet's name renames it: a playlist the user made. A track's or a video's file is renamed in Edit
 * metadata; everything else is named by what its tracks say - an album, an artist - or by the app.
 */
val OptionsTarget.isRenamable: Boolean
    get() = this is OptionsTarget.ForPlaylist && !playlist.isBuiltIn

/** The sheet's headline - Auxio's `menuName`. */
@Composable
fun OptionsTarget.name(): String = when (this) {
    is OptionsTarget.ForTrack -> track.title
    is OptionsTarget.ForAlbum -> album.title
    is OptionsTarget.ForArtist -> artist.name
    is OptionsTarget.ForGenre -> genre.name
    is OptionsTarget.ForPlaylist -> playlist.title
    is OptionsTarget.ForFolder -> folder.name
    is OptionsTarget.ForSelection -> mediaCountLabel(tracks)
}

/** The line under the name - Auxio's `menuInfo`. */
@Composable
fun OptionsTarget.infoLine(): String = when (this) {
    is OptionsTarget.ForTrack -> if (track.isVideo) track.videoFacts() else track.artist
    is OptionsTarget.ForAlbum -> album.artistName
    is OptionsTarget.ForArtist ->
        albumCountLabel(artist.albumCount) + InfoSeparator + trackCountLabel(artist.trackCount)
    is OptionsTarget.ForGenre ->
        artistCountLabel(genre.artistCount) + InfoSeparator + trackCountLabel(genre.trackCount)
    is OptionsTarget.ForPlaylist -> mediaCountLabel(playlist.trackCount, playlist.videoCount)
    is OptionsTarget.ForFolder -> folder.itemCountLabel()
    is OptionsTarget.ForSelection -> formatDuration(tracks.sumOf { it.durationMs })
}

/** A count of albums, or Auxio's `def_album_count` for one that holds none. */
@Composable
private fun albumCountLabel(count: Int): String =
    if (count == 0) stringResource(R.string.library_no_albums) else countLabel(R.plurals.library_albums, count)

/** A count of artists, or Auxio's `def_artist_count` for one that holds none. */
@Composable
private fun artistCountLabel(count: Int): String =
    if (count == 0) stringResource(R.string.library_no_artists) else countLabel(R.plurals.library_artists, count)
