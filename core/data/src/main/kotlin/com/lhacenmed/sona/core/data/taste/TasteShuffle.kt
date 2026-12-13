package com.lhacenmed.sona.core.data.taste

import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.di.DefaultDispatcher
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.database.dao.PlayStatsDao
import com.lhacenmed.sona.core.datastore.ShuffleSettings
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A listen under way is written down again and again; what it says can wait this long. */
private const val LEARN_EVERY_MS = 60_000L

/**
 * The one place a shuffle's order is made: by the user's taste - see [Tastes] - or, with [ShuffleSettings.byTaste] off, at random.
 * Either way the songs the user keeps out of shuffle come last. Taste is kept in memory, as a queue is dealt at once.
 */
@Singleton
class TasteShuffle @Inject constructor(
    private val repository: LibraryRepository,
    private val playStatsDao: PlayStatsDao,
    private val settings: ShuffleSettings,
    @ApplicationScope scope: CoroutineScope,
    @DefaultDispatcher dispatcher: CoroutineDispatcher,
) {
    @Volatile private var tastes = Tastes()

    /** The songs the user keeps out of shuffle, followed at once rather than learned - see [TasteSignal.KEPT_OUT_OF_SHUFFLE]. */
    val keptOut: StateFlow<Set<Long>> = playStatsDao.observeTasteSignalsOfKinds(TasteSignal.standingNames)
        .map { signals -> tastesOf(emptyList(), emptyMap(), 0L, signals).keptOut }
        .flowOn(dispatcher)
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    init {
        scope.launch(dispatcher) {
            // Forgotten, taste starts over from the reset - the listens themselves kept, for Listening stats.
            settings.tasteResetAt.flow.distinctUntilChanged().collectLatest { resetAt ->
                // shortcut: two years of listens are read again each time, at most once a minute; keep sums per song if that gets slow
                val since = maxOf(System.currentTimeMillis() - TASTE_WINDOW_MS, resetAt)
                combine(
                    playStatsDao.observeSongListens(since),
                    playStatsDao.observeUndatedPlays(),
                    playStatsDao.observeTasteSignals(since),
                    ::Triple,
                ).collect { (listens, undated, signals) ->
                    val undatedPlays = if (resetAt == 0L) undated.filterNot { it.isVideo }.associate { it.trackId to it.playCount } else emptyMap()
                    tastes = tastesOf(listens, undatedPlays, System.currentTimeMillis(), signals, repository.tracksById.value)
                    delay(LEARN_EVERY_MS.milliseconds)
                }
            }
        }
    }

    /** An order over a queue of [trackIds] - null for what is no song of the library's, which nothing is known of. */
    fun order(trackIds: List<Long?>): List<Int> {
        val keptOut = keptOut.value
        val isKeptOut = { index: Int -> trackIds[index]?.let { it in keptOut } == true }
        if (!settings.byTaste.value) return trackIds.indices.shuffled().sortedBy(isKeptOut)
        val tracksById = repository.tracksById.value
        val favorites = repository.favoriteTrackIds.value
        val now = System.currentTimeMillis()
        val songs = trackIds.map { id -> id?.let(tracksById::get)?.takeIf { !it.isVideo } }
        return shuffledByWeight(
            weights = songs.map { song -> song?.let { tastes.weightOf(it.id, it.id in favorites, now) } ?: 1.0 },
            artists = songs.map { song -> song?.takeIf { it.artist != UnknownNames.ARTIST }?.artistId },
        ).sortedBy(isKeptOut)
    }

    /** Where a shuffle of [tracks], any of which may come first, starts. */
    fun startIn(tracks: List<Track>): Int = order(tracks.map { it.id }).first()
}
