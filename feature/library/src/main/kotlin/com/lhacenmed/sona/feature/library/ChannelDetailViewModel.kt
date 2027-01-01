package com.lhacenmed.sona.feature.library

import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.artist.ArtistPictures
import com.lhacenmed.sona.core.data.artist.channelPictureIdOf
import com.lhacenmed.sona.core.data.sort.LibrarySortOrders
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.sort.SortableList
import com.lhacenmed.sona.feature.library.sort.SortControl
import com.lhacenmed.sona.feature.library.sort.control
import com.lhacenmed.sona.feature.playback.PlaybackController
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel(assistedFactory = ChannelDetailViewModel.Factory::class)
class ChannelDetailViewModel @AssistedInject constructor(
    @Assisted name: String,
    repository: LibraryRepository,
    sortOrders: LibrarySortOrders,
    playbackController: PlaybackController,
    continueWatching: ContinueWatching,
    librarySettings: LibrarySettings,
    artistPictures: ArtistPictures,
) : TrackListDetailViewModel(playbackController, repository, librarySettings, continueWatching) {

    @AssistedFactory
    interface Factory {
        fun create(name: String): ChannelDetailViewModel
    }

    init {
        artistPictures.onChannelOpened(name)
    }

    /** What its picture is kept by - see [channelPictureIdOf] - and the picture, where it has one. */
    val pictureId: Long = channelPictureIdOf(name)
    val picture: StateFlow<String?> = artistPictures.uris.map { it[pictureId] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override val playbackParent: PlaybackParent = PlaybackParent.Channel(name)

    override val tracks: StateFlow<LibraryContent<Track>> = repository.channelVideos(name)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryContent.Loading)

    override val sort: SortControl = sortOrders.control(SortableList.CHANNEL_VIDEOS, name)
}
