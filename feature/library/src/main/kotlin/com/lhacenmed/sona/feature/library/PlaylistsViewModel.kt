package com.lhacenmed.sona.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.common.coroutines.runSuspendCatching
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.data.sort.LibrarySortOrders
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.datastore.stateIn
import com.lhacenmed.sona.core.designsystem.component.coverSeed
import com.lhacenmed.sona.core.model.CollageLayout
import com.lhacenmed.sona.core.model.ListLayout
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.sort.SortableList
import com.lhacenmed.sona.feature.library.playlist.withReordered
import com.lhacenmed.sona.feature.library.sort.SortControl
import com.lhacenmed.sona.feature.library.sort.control
import com.lhacenmed.sona.feature.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val repository: LibraryRepository,
    sortOrders: LibrarySortOrders,
    playbackController: PlaybackController,
    private val librarySettings: LibrarySettings,
) : ViewModel() {

    /** How the playlists are laid out: a row each, or covers side by side. */
    val layout: StateFlow<ListLayout> = librarySettings.playlistsLayout.stateIn(viewModelScope)

    fun setLayout(layout: ListLayout) {
        viewModelScope.launch { librarySettings.setPlaylistsLayout(layout) }
    }

    /** The shelves folded away, by name, kept for the next time they are shown. */
    val foldedShelves: Set<String> get() = librarySettings.foldedPlaylistShelves.value

    fun setFoldedShelves(shelves: Set<String>) {
        viewModelScope.launch { librarySettings.setFoldedPlaylistShelves(shelves) }
    }

    /** Keeps [playlistIds] - a part of the playlists - in this order among the rest, which stay where they are. */
    fun arrange(playlistIds: List<Long>) =
        sort.arrange(repository.playlists.value.itemsOrEmpty.filterNot { it.isBuiltIn }.map { it.id }.withReordered(playlistIds))

    fun renameFolder(name: String, newName: String) {
        viewModelScope.launch { repository.renamePlaylistFolder(name, newName) }
    }

    /** Deletes a folder of playlists by taking [playlistIds], all it holds, out of it. */
    fun deleteFolder(playlistIds: List<Long>, onFinished: (succeeded: Boolean) -> Unit) {
        viewModelScope.launch { onFinished(runSuspendCatching { repository.setPlaylistFolder(playlistIds, null) }.isSuccess) }
    }

    /** Already shared from the application scope, so this only hands it on. */
    val playlists: StateFlow<LibraryContent<Playlist>> = repository.playlists

    /** What the rows mark as playing - see [LibraryPlayback]. */
    val playback: StateFlow<LibraryPlayback> = libraryPlayback(playbackController, repository)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryPlayback())

    val sort: SortControl = sortOrders.control(SortableList.PLAYLISTS)

    /** The section each playlist sits in, by its id, under [sort] - what the fast scroller's popup names. */
    val playlistSections: StateFlow<(playlistId: Long) -> String?> = repository.playlistSections

    val favoritesPlaylistId: Long get() = repository.favoritesPlaylistId

    /** Favorites' own cover, as its row shows it - see [playlistCover]. */
    val favoritesCover: StateFlow<ShortcutCover?> = playlistCover { it.id == favoritesPlaylistId }

    /**
     * The cover of the playlist the chosen sort puts first, as its row shows it - so re-sorting, or the
     * top playlist changing, changes the Playlists card with it. Favorites is left out: it keeps the top
     * whatever the sort, and has a card of its own.
     */
    val playlistsCover: StateFlow<ShortcutCover?> = playlistCover { !it.isBuiltIn }

    /** The cover of the track played last, or null when nothing has been played. */
    val recentlyPlayedCover: StateFlow<ShortcutCover?> = repository.recentlyPlayedTracks().topCover()

    fun renamePlaylist(playlistId: Long, name: String) {
        viewModelScope.launch { repository.renamePlaylist(playlistId, name) }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch { repository.createPlaylist(name) }
    }

    /** Creates a playlist holding everything the library already knows about under [folderPath]. */
    fun createPlaylistFromFolder(name: String, folderPath: String) {
        viewModelScope.launch {
            val playlistId = repository.createPlaylist(name) ?: return@launch
            repository.addTracksToPlaylist(playlistId, tracksUnder(folderPath))
        }
    }

    /**
     * Creates a playlist from an M3U file, as it was exported - its order and sort included: see
     * [LibraryRepository.importPlaylist].
     *
     * The file is read before the playlist is created, so an import that resolves nothing leaves
     * nothing behind - an empty playlist named after a failed import is worse than no playlist.
     */
    fun importIntoNewPlaylist(
        name: String,
        openStream: () -> InputStream?,
        onResult: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val file = readPlaylistFile(openStream, repository.allTracks)
            onResult(repository.importPlaylist(name, file))
        }
    }

    /**
     * Tracks the library holds anywhere beneath [folderPath] - its videos with its music.
     *
     * Filtered from the list already in memory rather than walking the filesystem as the reference
     * app does: everything under that folder was found by the last scan, so the answer is already
     * here and the picker does not have to wait on I/O.
     */
    private fun tracksUnder(folderPath: String): List<Long> =
        repository.allTracks
            .filter { it.folderPath == folderPath || it.folderPath.startsWith("$folderPath/") }
            .map { it.id }

    /**
     * The shortcut cover of the first playlist [matches] picks - null while there is none, or it has
     * nothing to show - kept current as the playlists change.
     *
     * Read from the playlists the library loads as the app starts, and started from the ones already in
     * memory rather than from nothing, so a card whose cover is known draws it on its first frame: nothing
     * waits on a query of its own, or on this being collected.
     */
    private fun playlistCover(matches: (Playlist) -> Boolean): StateFlow<ShortcutCover?> {
        fun coverIn(content: LibraryContent<Playlist>) = content.itemsOrEmpty.firstOrNull(matches)?.shortcutCover()
        return repository.playlists
            .map(::coverIn)
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), coverIn(repository.playlists.value))
    }

    /** The cover of whichever track a list shows first, kept current as the list changes. */
    private fun Flow<LibraryContent<Track>>.topCover(): StateFlow<ShortcutCover?> =
        map { content -> content.itemsOrEmpty.firstOrNull()?.let { ShortcutCover.Track(it.coverArtUri) } }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/**
 * How a shortcut card previews this playlist, as its row shows its cover: laid out, when its cover is a
 * collage, and otherwise the one cover it was given or its sort puts first. Null while it has none to show.
 */
private fun Playlist.shortcutCover(): ShortcutCover? = when {
    coverArtUris.isEmpty() -> null
    cover is PlaylistCover.Collage -> ShortcutCover.Playlist(coverArtUris, coverSeed, coverLayout)
    else -> ShortcutCover.Track(coverArtUris.first())
}

/** What a shortcut card previews of its list. */
sealed interface ShortcutCover {
    /**
     * The cover of the track the list shows first. Held apart from the list being empty, so a first
     * track without artwork still previews the default cover.
     */
    data class Track(val coverArtUri: String?) : ShortcutCover

    /** A playlist's own cover: [coverArtUris] laid out as its row lays them, [seed] keeping them so. */
    data class Playlist(val coverArtUris: List<String>, val seed: Int, val layout: CollageLayout) : ShortcutCover
}
