package com.lhacenmed.sona.core.data.taste

import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.database.dao.PlayStatsDao
import com.lhacenmed.sona.core.database.entity.TasteSignalEntity
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import com.lhacenmed.sona.core.model.Track
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Each thing the user can do to a song that says how they feel about it - the one list of them. What one says is a listen's
 * worth: its [value] on the scale a listen is scored on - 0.5 neutral, 1 heard through, 1.5 asked for and heard through - and
 * as many listens' [weight]. Stored by name, so one is never renamed; a new one is added here and recorded where it is done.
 */
enum class TasteSignal(internal val value: Double, internal val weight: Double) {
    /** Hearted: the plainest liking there is - and again on each favoriting, a song taken out to be put back on top. */
    FAVORITED(value = 1.5, weight = 3.0),

    /** Taken out of Favorites for good - not to be put straight back, which says nothing: see [RE_FAVORITE_MS]. */
    UNFAVORITED(value = 0.0, weight = 2.0),

    /** Its album, artist or genre hearted: each of its songs a little liked. */
    COLLECTION_FAVORITED(value = 1.25, weight = 1.0),

    /** Asked to play next: wanted now, over everything else queued. */
    QUEUED_NEXT(value = 1.5, weight = 1.0),

    /** Added to the queue: wanted, though not before what is there. */
    QUEUED_LAST(value = 1.25, weight = 0.75),

    /** Taken out of the queue, other than while playing: not wanted now. */
    UNQUEUED(value = 0.25, weight = 0.5),

    /** Put in a playlist: kept to be heard again. */
    PLAYLIST_ADDED(value = 1.5, weight = 2.0),

    /** Taken out of a playlist - often only moved to another, so it says little. */
    PLAYLIST_REMOVED(value = 0.25, weight = 0.5),

    /** Shared with someone. */
    SHARED(value = 1.5, weight = 2.0),

    /** Its tags or lyrics put right by hand: cared for. */
    TAGS_EDITED(value = 1.25, weight = 1.0),

    /** Sought back into while it played: a part heard again. */
    REPLAYED(value = 1.5, weight = 1.0),

    /** Its lyrics opened: followed along. */
    LYRICS_OPENED(value = 1.25, weight = 0.5),

    /** Asked for by the user: Play more often, Play less often. */
    PLAYED_MORE(value = 1.5, weight = 4.0),
    PLAYED_LESS(value = 0.0, weight = 4.0),

    /** Kept out of shuffle until let back in - a choice that stands, never learned, faded or reset: see [Tastes.keptOut]. */
    KEPT_OUT_OF_SHUFFLE(value = 0.0, weight = 0.0),
    LET_INTO_SHUFFLE(value = 0.0, weight = 0.0),
    ;

    internal val isStanding: Boolean get() = this == KEPT_OUT_OF_SHUFFLE || this == LET_INTO_SHUFFLE

    /** Told rather than learned: kept even while listening history is paused. */
    internal val isAsked: Boolean get() = isStanding || this == PLAYED_MORE || this == PLAYED_LESS

    internal companion object {
        val standingNames = entries.filter { it.isStanding }.map { it.name }
    }
}

/** A song taken out of Favorites and put back within this long was being moved to the top, not liked any less. */
internal const val RE_FAVORITE_MS = 24L * 60 * 60 * 1000

/** Writes down what the user does to songs, for taste to learn from - see [TasteSignal]. */
@Singleton
class TasteSignals @Inject constructor(
    private val playStatsDao: PlayStatsDao,
    // Lazily: the library records here as it favorites.
    private val repository: Lazy<LibraryRepository>,
    private val playbackSettings: PlaybackSettings,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /**
     * [signal], done to [tracks]. Only the library's songs are kept - never a video, nor a Private Folder item, whose ids are
     * its own - and, while listening history is paused, only what the user asked for. One action over many songs says less of each - a whole album
     * queued is not each of its songs chosen - so its strength is shared among them.
     */
    fun record(signal: TasteSignal, tracks: Collection<Track>) {
        if (playbackSettings.pausesListenHistory.value && !signal.isAsked) return
        val library = repository.get().tracksById.value
        val ids = tracks.filter { !it.isVideo && library[it.id]?.path == it.path }.map { it.id }.distinct().ifEmpty { return }
        val at = System.currentTimeMillis()
        val strength = (1.0 / sqrt(ids.size.toDouble())).toFloat()
        scope.launch { playStatsDao.insertTasteSignals(ids.map { TasteSignalEntity(it, at, signal.name, strength) }) }
    }

    /** [signal], done to the library's songs [songIds]. */
    fun recordSongs(signal: TasteSignal, songIds: Collection<Long>) {
        val library = repository.get().tracksById.value
        record(signal, songIds.mapNotNull(library::get))
    }
}
