package com.lhacenmed.sona.feature.library.stats

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.common.di.DefaultDispatcher
import com.lhacenmed.sona.core.common.coroutines.launchOperation
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.stats.StatsMedia
import com.lhacenmed.sona.core.data.stats.StatsPeriod
import com.lhacenmed.sona.core.data.stats.StatsSpan
import com.lhacenmed.sona.core.data.stats.ListeningStats
import com.lhacenmed.sona.core.data.stats.Ranked
import com.lhacenmed.sona.core.data.stats.listeningStatsOf
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.data.itemsOrNull
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import com.lhacenmed.sona.core.model.Album
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.core.model.Genre
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import com.lhacenmed.sona.feature.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.Serializable
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What Listening stats is asked to show: a period, and which kinds of item. */
data class StatsChoice(val period: StatsPeriod, val media: StatsMedia) : Serializable

/** What Your top ranks. */
enum class TopCategory { SONGS, VIDEOS, ARTISTS, ALBUMS, GENRES }

/** One thing ranked in Your top, and what it came to. */
@Immutable
sealed interface TopItem {
    val plays: Int

    data class OfTrack(val track: Track, override val plays: Int) : TopItem
    data class OfArtist(val artist: Artist, override val plays: Int) : TopItem
    data class OfAlbum(val album: Album, override val plays: Int) : TopItem
    data class OfGenre(val genre: Genre, override val plays: Int) : TopItem
}

/** A choice's numbers, with everything they name. */
@Immutable
class StatsContent(
    val choice: StatsChoice,
    val today: LocalDate,
    val stats: ListeningStats,
    /** Nothing has been heard yet - nor, in All time, counted before dates were kept. */
    val isFirst: Boolean,
    /** By category, those with anything to rank. */
    val top: Map<TopCategory, List<TopItem>>,
    val newTracks: List<Track>,
    val cameBack: Track?,
) {
    /** All time, with no listen dated yet: only what was counted before dates were kept. */
    val isUndatedOnly: Boolean get() = stats.listenCount == 0 && stats.undatedPlays > 0
    val isEmpty: Boolean get() = stats.listenCount == 0 && stats.undatedPlays == 0
    val isCurrent: Boolean get() = today in choice.period
    val hasEarlier: Boolean get() = choice.period.span != StatsSpan.ALL_TIME && stats.firstDay?.let { it < choice.period.start } == true
}

/** Works out [StatsContent], for the screen and the full lists it opens. */
class StatsContents @Inject constructor(
    private val repository: LibraryRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    /** [choice]'s numbers, kept up to date. */
    fun of(choice: StatsChoice): Flow<StatsContent> = combine(
        repository.listeningRecord,
        repository.loadedTracksById.mapNotNull { it },
        combine(repository.artists, repository.albums, repository.genres, ::Triple),
    ) { record, tracksById, (artists, albums, genres) ->
        val today = LocalDate.now()
        val stats = listeningStatsOf(record, tracksById, choice.period, choice.media, today)
        val artistsById = artists.itemsOrEmpty.filter { it.name != UnknownNames.ARTIST }.associateBy { it.id }
        val albumsById = albums.itemsOrEmpty.filter { it.title != UnknownNames.ALBUM }.associateBy { it.id }
        val genresById = genres.itemsOrEmpty.filter { it.name != UnknownNames.GENRE }.associateBy { it.id }
        fun tracksOf(ranked: List<Ranked>) = ranked.map { TopItem.OfTrack(tracksById.getValue(it.id), it.plays) }
        StatsContent(
            choice = choice,
            today = today,
            stats = stats,
            isFirst = record.listens.isEmpty() && (choice.period.span != StatsSpan.ALL_TIME || record.undatedPlays.isEmpty()),
            top = mapOf(
                TopCategory.SONGS to tracksOf(stats.songs),
                TopCategory.VIDEOS to tracksOf(stats.videos),
                TopCategory.ARTISTS to stats.artists.mapNotNull { ranked -> artistsById[ranked.id]?.let { TopItem.OfArtist(it, ranked.plays) } },
                TopCategory.ALBUMS to stats.albums.mapNotNull { ranked -> albumsById[ranked.id]?.let { TopItem.OfAlbum(it, ranked.plays) } },
                TopCategory.GENRES to stats.genres.mapNotNull { ranked -> genresById[ranked.id]?.let { TopItem.OfGenre(it, ranked.plays) } },
            ).filterValues { it.isNotEmpty() },
            newTracks = stats.newTrackIds.map(tracksById::getValue),
            cameBack = stats.cameBack?.let { tracksById[it.trackId] },
        )
    }.conflate().flowOn(defaultDispatcher)
}

@HiltViewModel
class ListeningStatsViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val playbackSettings: PlaybackSettings,
    private val playbackController: PlaybackController,
    contents: StatsContents,
) : ViewModel() {

    private val _choice = MutableStateFlow(StatsChoice(StatsPeriod.of(StatsSpan.WEEK, LocalDate.now()), StatsMedia.ALL))
    val choice: StateFlow<StatsChoice> = _choice

    /** Null until the first numbers are worked out; then the last ones, until the next are. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val content: StateFlow<StatsContent?> = _choice
        .flatMapLatest(contents::of)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val isPaused: StateFlow<Boolean> = playbackSettings.pausesListenHistory.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), playbackSettings.pausesListenHistory.value)

    /** The [span] now is in. */
    fun onSpan(span: StatsSpan) = set { it.copy(period = StatsPeriod.of(span, LocalDate.now())) }

    fun onEarlier() = set { it.copy(period = it.period.earlier()) }

    fun onLater() = set { it.copy(period = it.period.later()) }

    fun onNow() = onSpan(_choice.value.period.span)

    fun onMedia(media: StatsMedia) = set { it.copy(media = media) }

    private fun set(change: (StatsChoice) -> StatsChoice) {
        _choice.value = change(_choice.value)
    }

    fun setPaused(paused: Boolean) {
        viewModelScope.launch { playbackSettings.setPausesListenHistory(paused) }
    }

    fun clearHistory(onFinished: (succeeded: Boolean) -> Unit) {
        viewModelScope.launchOperation(onFinished) { repository.clearListenHistory() }
    }

    /** Plays [tracks] from [index], as Your top - the list they are ranked in. */
    fun play(tracks: List<Track>, index: Int = 0) {
        if (index in tracks.indices) playbackController.playTracks(tracks, index, PlaybackParent.MostPlayed)
    }

    /** Plays [item]: a track, among [items] it is ranked with; a collection, whole. */
    fun play(item: TopItem, items: List<TopItem>) {
        val parent = when (item) {
            is TopItem.OfTrack -> {
                val tracks = items.filterIsInstance<TopItem.OfTrack>().map { it.track }
                play(tracks, tracks.indexOf(item.track))
                return
            }
            is TopItem.OfArtist -> PlaybackParent.Artist(item.artist.id)
            is TopItem.OfAlbum -> PlaybackParent.Album(item.album.id)
            is TopItem.OfGenre -> PlaybackParent.Genre(item.genre.id)
        }
        viewModelScope.launch {
            val tracks = repository.collectionTracks(parent).mapNotNull { it.itemsOrNull }.first()
            if (tracks.isNotEmpty()) playbackController.playTracks(tracks, 0, parent)
        }
    }

    /** Plays the tracks [category] ranks - for collections, the songs they are ranked by. */
    fun playAll(content: StatsContent, category: TopCategory) {
        val ranked = content.top[category]?.takeIf { it.first() is TopItem.OfTrack } ?: content.top[TopCategory.SONGS] ?: content.top[TopCategory.VIDEOS]
        play(ranked.orEmpty().filterIsInstance<TopItem.OfTrack>().map { it.track })
    }

    fun shuffleAll() {
        val tracks = repository.tracks.value.itemsOrEmpty
        if (tracks.isNotEmpty()) playbackController.playTracks(tracks, playbackController.shuffleStartIn(tracks), parent = null, shuffled = true)
    }
}
