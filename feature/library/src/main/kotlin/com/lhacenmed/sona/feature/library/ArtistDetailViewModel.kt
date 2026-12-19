package com.lhacenmed.sona.feature.library

import com.lhacenmed.sona.core.datastore.LibrarySettings
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.artist.ArtistPictures
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.data.sort.LibrarySortOrders
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.genres
import com.lhacenmed.sona.core.model.sort.SortableList
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.sort.SortControl
import com.lhacenmed.sona.feature.library.sort.control
import com.lhacenmed.sona.feature.playback.PlaybackController
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel(assistedFactory = ArtistDetailViewModel.Factory::class)
class ArtistDetailViewModel @AssistedInject constructor(
    @Assisted artistId: Long,
    repository: LibraryRepository,
    sortOrders: LibrarySortOrders,
    playbackController: PlaybackController,
    continueWatching: ContinueWatching,
    librarySettings: LibrarySettings,
    artistPictures: ArtistPictures,
) : TrackListDetailViewModel(playbackController, repository, librarySettings, continueWatching) {

    @AssistedFactory
    interface Factory {
        fun create(artistId: Long): ArtistDetailViewModel
    }

    init {
        artistPictures.onArtistOpened(artistId)
    }

    override val playbackParent: PlaybackParent = PlaybackParent.Artist(artistId)

    val artist: StateFlow<Artist?> = repository.artist(artistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override val tracks: StateFlow<LibraryContent<Track>> = repository.artistTracks(artistId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryContent.Loading)

    override val sort: SortControl = sortOrders.control(SortableList.ARTIST_TRACKS, artistId.toString())

    /**
     * The artist's albums, then the albums it appears on - those holding its tracks under another
     * artist's name - as Auxio's explicit and implicit albums. Sona reads no release types, so every
     * album of the artist's own is one "Albums" section rather than Auxio's EPs, singles and so on.
     */
    override val sections: StateFlow<List<DetailSection>> = combine(repository.albums, tracks) { albums, tracks ->
        val albumIdsWithTracks = tracks.itemsOrEmpty.mapTo(HashSet()) { it.albumId }
        val (own, appearances) = albums.itemsOrEmpty
            .filter { artistId in it.artistIds || it.id in albumIdsWithTracks }
            .sortedWith(ArtistAlbumOrder)
            .partition { artistId in it.artistIds }
        listOfNotNull(
            own.takeIf { it.isNotEmpty() }?.let { DetailSection.Albums(R.string.library_albums_title, it) },
            appearances.takeIf { it.isNotEmpty() }?.let { DetailSection.Albums(R.string.detail_appears_on, it) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The genres the artist's tracks are filed under, for the header - Auxio's artist subhead. */
    val genreNames: StateFlow<List<String>> = tracks.map { tracks ->
        tracks.itemsOrEmpty.flatMap { it.genres }.distinct()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}
