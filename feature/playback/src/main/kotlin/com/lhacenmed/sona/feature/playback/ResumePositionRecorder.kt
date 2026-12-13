package com.lhacenmed.sona.feature.playback

import android.os.Handler
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.database.dao.ResumePositionDao
import com.lhacenmed.sona.core.datastore.VideoSettings
import com.lhacenmed.sona.core.downloader.LiveDownloads
import com.lhacenmed.sona.core.vault.VaultRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** How far a video coming up is already where whoever started it took it somewhere: it is not moved to where it was left. */
private const val ALREADY_MOVED_MS = 1_000L

/** How often a video playing has where it is written down - so the app closing, or stopped, loses no more of it. */
private const val CHECKPOINT_MS = 10_000L

/** Where one [PlaybackSpace]'s resume positions are kept, by the id each item has in it. */
internal interface ResumePositionStore {
    /** Every position kept, and again each time they change - written by something else too, a restore. */
    fun observe(): Flow<Map<Long, Long>>
    suspend fun save(id: Long, positionMs: Long)
    suspend fun forget(id: Long)
}

/** The library's videos' positions, in its own database. */
private fun ResumePositionDao.asResumePositionStore() = object : ResumePositionStore {
    override fun observe() = observeAll().map { rows -> rows.associate { it.trackId to it.positionMs } }
    override suspend fun save(id: Long, positionMs: Long) = this@asResumePositionStore.save(id, positionMs)
    override suspend fun forget(id: Long) = delete(id)
}

/** The Private Folder's videos' positions, kept in the vault with the rest of it. */
private fun VaultRepository.asResumePositionStore() = object : ResumePositionStore {
    // Only ever written here: read once.
    override fun observe() = flow { emit(resumePositions()) }
    override suspend fun save(id: Long, positionMs: Long) = saveResumePosition(id, positionMs)
    override suspend fun forget(id: Long) = forgetResumePosition(id)
}

/** Positions held in memory alone - those of videos played as they download, until each is saved into the library. */
private object HeldInMemory : ResumePositionStore {
    override fun observe() = flowOf(emptyMap<Long, Long>())
    override suspend fun save(id: Long, positionMs: Long) = Unit
    override suspend fun forget(id: Long) = Unit
}

/**
 * One space's positions, kept in memory as they are stored - this the one writer of those it plays, and a restore adding
 * those of videos the space had none for, which are taken in as they arrive.
 */
private class ResumeBook(private val store: ResumePositionStore, private val writeScope: CoroutineScope) {
    private val positionsMs = HashMap<Long, Long>()

    /** Those forgotten here - watched to the end - which a store yet to catch up may still hold, not to be taken back. */
    private val forgotten = HashSet<Long>()

    /** Whether [positionsMs] holds what was stored - until then, one missing from it may still be stored. */
    private var isLoaded = false

    init {
        writeScope.launch(Dispatchers.Main) {
            store.observe().flowOn(Dispatchers.IO).collect { stored ->
                // One held here is the newer: written by this book, or on its way to the store.
                stored.forEach { (id, positionMs) -> if (id !in forgotten) positionsMs.putIfAbsent(id, positionMs) }
                isLoaded = true
            }
        }
    }

    operator fun get(id: Long): Long? = positionsMs[id]

    fun save(id: Long, positionMs: Long) {
        forgotten.remove(id)
        if (positionsMs.put(id, positionMs) == positionMs) return
        writeScope.launch(Dispatchers.IO) { store.save(id, positionMs) }
    }

    fun forget(id: Long) {
        forgotten.add(id)
        if (positionsMs.remove(id) == null && isLoaded) return
        writeScope.launch(Dispatchers.IO) { store.forget(id) }
    }
}

/**
 * Where every video was left - PLAYit's Resume - the one record for every player that plays one. Read at once rather than
 * after a look in the database, so a video can start where it was left rather than be moved there.
 *
 * A video played as it downloads is kept by its download until it is saved into the library, then as the track it became -
 * so it is found again however it is next played.
 *
 * Used on the main thread, as the players' callbacks are. Writes go to the application's scope, so the position written
 * as a player goes is not lost with it.
 */
@Singleton
class ResumePositions @Inject constructor(
    resumePositionDao: ResumePositionDao,
    vault: VaultRepository,
    private val videoSettings: VideoSettings,
    private val liveDownloads: LiveDownloads,
    private val library: LibraryRepository,
    @ApplicationScope private val writeScope: CoroutineScope,
) {
    private val books = mapOf(
        PlaybackSpace.Library to ResumeBook(resumePositionDao.asResumePositionStore(), writeScope),
        PlaybackSpace.Private to ResumeBook(vault.asResumePositionStore(), writeScope),
    )

    private val libraryBook = books.getValue(PlaybackSpace.Library)

    /** The videos played as they download, by their downloads' ids. */
    private val downloadingBook = ResumeBook(HeldInMemory, writeScope)

    // After every property, which what it launches reads.
    init {
        // A download left part-watched is saved into the library: where it was left goes with it.
        writeScope.launch(Dispatchers.Main) {
            combine(liveDownloads.downloads, library.tracksById) { downloads, _ -> downloads.keys }.collect { ids -> ids.forEach(::savedTrackOf) }
        }
    }

    /** Where [this] video's position is kept, and by which id - null where none is kept. */
    private val MediaItem.place: Pair<ResumeBook, Long>?
        get() {
            if (!isVideo || !videoSettings.resume.value) return null
            val downloadId = liveDownloadId ?: return idInSpace?.let { books.getValue(space) to it }
            return savedTrackOf(downloadId)?.let { libraryBook to it } ?: (downloadingBook to downloadId)
        }

    /**
     * The library track [downloadId] saved, once the library has read it - where it was left while downloading moved to it, as
     * its own from then.
     */
    private fun savedTrackOf(downloadId: Long): Long? {
        val path = liveDownloads.downloads.value[downloadId]?.saved?.path ?: return null
        val trackId = library.tracksById.value.values.firstOrNull { it.path == path }?.id ?: return null
        downloadingBook[downloadId]?.let { positionMs ->
            libraryBook.save(trackId, positionMs)
            downloadingBook.forget(downloadId)
        }
        return trackId
    }

    /** Where [item] is to start: where it was left, or from its beginning. */
    internal fun startPositionOf(item: MediaItem): Long {
        val (book, id) = item.place ?: return 0L
        return book[id] ?: 0L
    }

    /** Writes down exactly where the video of [item] was left - or forgets it, at its very beginning; at its end, it was [watched]. */
    internal fun record(item: MediaItem, positionMs: Long) {
        val durationMs = item.mediaMetadata.durationMs?.takeIf { it > 0L }
        if (durationMs != null && positionMs >= durationMs) return watched(item)
        val (book, id) = item.place ?: return
        if (positionMs <= 0L) book.forget(id) else book.save(id, positionMs)
    }

    /**
     * [item] has been watched to its end: where it was left is forgotten, so it starts over, and a library video is marked
     * watched - whether or not positions are kept - nothing else about how it plays changed.
     */
    internal fun watched(item: MediaItem) {
        item.place?.let { (book, id) -> book.forget(id) }
        if (!item.isVideo || item.space != PlaybackSpace.Library) return
        val downloadId = item.liveDownloadId
        // One still downloading is no track of the library's yet.
        val trackId = (if (downloadId != null) savedTrackOf(downloadId) else item.idInSpace) ?: return
        writeScope.launch { library.setWatched(listOf(trackId), watched = true) }
    }
}

/**
 * Keeps [positions] as [player] plays, attached to the player itself so it holds however the video was played and left. A
 * video is written down as it plays, and as it is left - paused, skipped, replaced or stopped - and forgotten, and marked
 * watched, once watched to its end. As one comes up from its beginning, it is moved straight to where it was left. Music is never touched.
 *
 * Runs on the player's thread, the main one, as its listener callbacks do.
 */
internal class ResumePositionRecorder(
    private val player: Player,
    private val positions: ResumePositions,
) : Player.Listener {
    private val checkpoints = Handler(player.applicationLooper)

    private val checkpoint = object : Runnable {
        override fun run() {
            recordCurrent()
            checkpoints.postDelayed(this, CHECKPOINT_MS)
        }
    }

    fun attach() = player.addListener(this)

    fun detach() {
        checkpoints.removeCallbacks(checkpoint)
        recordCurrent()
        player.removeListener(this)
    }

    private fun recordCurrent() {
        // At its end, it is forgotten - see onPlaybackStateChanged - never written down there.
        if (player.playbackState == Player.STATE_ENDED) return
        player.currentMediaItem?.let { positions.record(it, player.currentPosition) }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem == null) return
        // Repeating, it played to its end and starts over: watched, as one played to its end and left is.
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return positions.watched(mediaItem)
        if (player.currentPosition >= ALREADY_MOVED_MS) return
        positions.startPositionOf(mediaItem).takeIf { it > 0L }?.let(player::seekTo)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        checkpoints.removeCallbacks(checkpoint)
        if (isPlaying) checkpoints.postDelayed(checkpoint, CHECKPOINT_MS) else recordCurrent()
    }

    // Played to its very end, the last of the queue - no other taking its place, which forgets it - it starts over next time.
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) player.currentMediaItem?.let(positions::watched)
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val left = oldPosition.mediaItem ?: return
        val isLeft = reason == Player.DISCONTINUITY_REASON_REMOVE || oldPosition.mediaItemIndex != newPosition.mediaItemIndex
        if (!isLeft) return
        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) positions.watched(left) else positions.record(left, oldPosition.positionMs)
    }
}
