package com.lhacenmed.sona.feature.library.uncounted

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import com.lhacenmed.sona.core.datastore.stateIn
import com.lhacenmed.sona.core.model.Album
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.core.model.Folder
import com.lhacenmed.sona.core.model.Genre
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.Playlist
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Every collection a play can come from, as the library lists them, and which of them count towards Most played. */
@HiltViewModel
internal class CountedCollectionsViewModel @Inject constructor(
    repository: LibraryRepository,
    private val playbackSettings: PlaybackSettings,
) : ViewModel() {

    val artists: StateFlow<LibraryContent<Artist>> = repository.artists
    val albums: StateFlow<LibraryContent<Album>> = repository.albums
    val genres: StateFlow<LibraryContent<Genre>> = repository.genres
    val folders: StateFlow<LibraryContent<Folder>> = repository.allFolders
    val playlists: StateFlow<LibraryContent<Playlist>> = repository.playlists

    /** The collections whose plays are kept out of Most played - every other one counts. */
    val uncountedParents: StateFlow<Set<PlaybackParent>> = playbackSettings.uncountedParents.stateIn(viewModelScope)

    /** Whether videos are listed in Most played beside songs. */
    val countsVideos: StateFlow<Boolean> = playbackSettings.countsVideosInMostPlayed.stateIn(viewModelScope)

    fun setCountsVideos(counted: Boolean) {
        viewModelScope.launch { playbackSettings.setCountsVideosInMostPlayed(counted) }
    }

    /** Has plays from [parents] count towards Most played where [counted], or keeps them out of it otherwise. */
    fun setCounted(parents: Collection<PlaybackParent>, counted: Boolean) {
        viewModelScope.launch { playbackSettings.setPlaysCounted(parents, counted) }
    }
}
