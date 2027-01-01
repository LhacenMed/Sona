package com.lhacenmed.sona.feature.tageditor.artist

import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.network.NetworkMonitor
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.artist.ArtistPictures
import com.lhacenmed.sona.core.data.artist.channelPictureIdOf
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.data.itemsOrNull
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.model.UnknownNames
import com.lhacenmed.sona.core.model.VARIOUS_ARTISTS
import com.lhacenmed.sona.core.model.channel
import com.lhacenmed.sona.feature.tageditor.net.Http
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** How long a picture is taken to be the latest, and an artist without one to have none yet. */
private val CheckEvery = 30.days

/** The sources failing for this many artists in a row are out of reach, and left until something changes. */
private const val FAILURES_BEFORE_GIVING_UP = 3

/** The names that are no artist's. */
private val NoArtists = setOf(UnknownNames.ARTIST, VARIOUS_ARTISTS, "Various", "VA").map { it.lowercase() }

/**
 * Gives every artist in the library their picture - see [ArtistPictureLookup] - one after another, the one whose page is open
 * first, and looks again every [CheckEvery] for a newer one. A picture the user chose is left as it is.
 *
 * Only while the user lets it and the device is online. The whole library is looked up over an unmetered network alone; on
 * mobile data, only the artist opened.
 */
@Singleton
class ArtistPictureFinder @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val artistPictures: ArtistPictures,
    private val librarySettings: LibrarySettings,
    private val networkMonitor: NetworkMonitor,
    @ApplicationScope private val scope: CoroutineScope,
) {

    private data class Search(
        val artistNames: Map<Long, String>,
        val openedArtistId: Long?,
        val isEveryArtist: Boolean,
        val chosenArtistIds: Set<Long>,
    )

    fun start() {
        scope.launch {
            val artistNames = libraryRepository.artists
                .filter { it is LibraryContent.Ready }
                .map { artists -> artists.itemsOrEmpty.associate { it.id to it.name } }
                .distinctUntilChanged()
            val canSearch = combine(librarySettings.showsArtistPictures.flow, networkMonitor.isOnline) { isWanted, isOnline -> isWanted && isOnline }
            combine(artistNames, artistPictures.openedArtistId, networkMonitor.isUnmetered, artistPictures.chosenArtistIds, canSearch) { names, opened, isUnmetered, chosen, can ->
                Search(names, opened, isUnmetered, chosen).takeIf { can }
            }
                .distinctUntilChanged()
                .collectLatest { search -> search?.let { findPictures(it) } }
        }
    }

    private suspend fun findPictures(search: Search) {
        val checkedAt = artistPictures.checkedAt()
        val oldest = System.currentTimeMillis() - CheckEvery.inWholeMilliseconds
        // Not once the artist leaves the library: turning Separate artists off and on again brings it back.
        // Nor a channel's, while it has a video here - known only once the videos are.
        libraryRepository.videos.value.itemsOrNull?.let { videos ->
            val kept = search.artistNames.keys + search.chosenArtistIds + videos.mapNotNull { it.channel?.let(::channelPictureIdOf) }
            checkedAt.forEach { (id, at) -> if (at < oldest && id !in kept) artistPictures.delete(id) }
        }

        val artistIds = listOfNotNull(search.openedArtistId) + if (search.isEveryArtist) search.artistNames.keys else emptySet()
        var failures = 0
        for (id in artistIds.distinct() - search.chosenArtistIds) {
            val name = search.artistNames[id] ?: continue
            if (name.lowercase() in NoArtists || (checkedAt[id] ?: 0L) >= oldest) continue
            failures = if (findPicture(id, name)) 0 else failures + 1
            if (failures == FAILURES_BEFORE_GIVING_UP) return
        }
    }

    /** Looks [name]'s picture up and keeps it. False where that is not settled, a source having failed, and is to be tried again. */
    private suspend fun findPicture(id: Long, name: String): Boolean {
        artistPictures.goneFrom(id)?.let { url -> if (artistPictures.keep(id, url, Http::bytes)) return true }
        val titles = libraryRepository.tracks.value.itemsOrEmpty.filter { id in it.artistIds }.map { it.title }
        val answer = ArtistPictureLookup.search(name, titles)
        if (answer.url != null && artistPictures.keep(id, answer.url, Http::bytes)) return true
        if (answer.isComplete) artistPictures.keepNone(id)
        return answer.isComplete
    }
}
