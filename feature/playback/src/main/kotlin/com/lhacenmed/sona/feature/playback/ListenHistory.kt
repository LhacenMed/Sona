package com.lhacenmed.sona.feature.playback

import androidx.media3.common.MediaItem
import com.lhacenmed.sona.core.data.taste.TasteSignal
import com.lhacenmed.sona.core.data.taste.TasteSignals
import com.lhacenmed.sona.core.database.dao.PlayStatsDao
import com.lhacenmed.sona.core.database.entity.ListenEntity
import com.lhacenmed.sona.core.vault.VaultRepository
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where every listen [PlayHistoryRecorder] notes is written down, by the [PlaybackSpace] it was heard in: the
 * library's as listens - what Recent, Your top and Listening stats are made of - and the Private Folder's as each item's play
 * count, kept in the vault with the rest of it so nothing of it reaches the library's database or a backup.
 */
@Singleton
class ListenHistory @Inject constructor(
    private val playStatsDao: PlayStatsDao,
    private val vault: VaultRepository,
    private val tasteSignals: TasteSignals,
) {
    /** [item] has started playing - which only the library keeps, for Recent: the folder has none. */
    internal suspend fun recordStarted(item: MediaItem, playedAt: Long) {
        if (item.space != PlaybackSpace.Library) return
        item.idInSpace?.let { playStatsDao.recordPlayStarted(it, playedAt) }
    }

    /** What the listen of [item] begun at [startedAt] has come to so far - see [PlayHistoryRecorder]. */
    internal suspend fun recordListen(
        item: MediaItem,
        startedAt: Long,
        listenedMs: Long,
        isPlay: Boolean,
        heardShare: Float,
        isChosen: Boolean,
        isSkipped: Boolean,
    ) {
        if (item.space != PlaybackSpace.Library) return
        val id = item.idInSpace ?: return
        val offset = ZoneId.systemDefault().rules.getOffset(Instant.ofEpochMilli(startedAt)).totalSeconds
        playStatsDao.recordListen(ListenEntity(id, startedAt, offset, listenedMs, isPlay, item.isVideo, heardShare, isChosen, isSkipped))
    }

    /** A part of [item] was heard again - which taste learns from, of the library's songs alone. */
    internal fun recordReplayed(item: MediaItem) {
        if (item.space == PlaybackSpace.Library) item.idInSpace?.let { tasteSignals.recordSongs(TasteSignal.REPLAYED, listOf(it)) }
    }

    /** A Private Folder [item] has played long enough to count. */
    internal suspend fun recordPrivatePlay(item: MediaItem) {
        if (item.space == PlaybackSpace.Private) item.idInSpace?.let { vault.countPlay(it) }
    }
}
