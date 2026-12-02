package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.lhacenmed.sona.core.database.entity.ListenEntity
import com.lhacenmed.sona.core.database.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

/** Every track's plays: the dated ones, and those from before dates were kept. The one place they are added up. */
internal const val PLAYS =
    """(SELECT trackId, SUM(amount) AS plays FROM (
        SELECT trackId, playCount AS amount FROM play_stats
        UNION ALL SELECT trackId, 1 AS amount FROM listens WHERE isPlay = 1
    ) GROUP BY trackId)"""

/** How many tracks Your top holds, [videoCount] of them videos. */
data class MostPlayedCount(
    val trackCount: Int,
    val videoCount: Int,
)

/** How many plays one track has - see [PLAYS]. */
data class TrackPlayCount(
    val trackId: Long,
    val playCount: Int,
)

/** A track's plays from before dates were kept. */
data class UndatedPlays(
    val trackId: Long,
    val playCount: Int,
    val isVideo: Boolean,
)

@Dao
interface PlayStatsDao {

    /** Every track played - what lists sorted by play count are ranked by. */
    @Query("SELECT p.trackId AS trackId, p.plays AS playCount FROM $PLAYS p WHERE p.plays > 0")
    fun observePlayCounts(): Flow<List<TrackPlayCount>>

    /** Stamps a track as just played, starting its row if this is the first time. */
    @Transaction
    suspend fun recordPlayStarted(trackId: Long, playedAt: Long) {
        startRow(trackId, playedAt)
        stampPlayed(trackId, playedAt)
    }

    /**
     * Starts [trackId]'s row, unplayed, where it has none - and none for a track the library no longer holds, taken out
     * as it played. Insert-then-update rather than `ON CONFLICT ... DO UPDATE`, which Android before 11 cannot read.
     */
    @Query("INSERT OR IGNORE INTO play_stats (trackId, playCount, lastPlayedAt) SELECT id, 0, :playedAt FROM tracks WHERE id = :trackId")
    suspend fun startRow(trackId: Long, playedAt: Long)

    @Query("UPDATE play_stats SET lastPlayedAt = :playedAt WHERE trackId = :trackId")
    suspend fun stampPlayed(trackId: Long, playedAt: Long)

    /** Writes [listen] down, or what it has come to since. It only ever grows, so writes landing out of order lose nothing. */
    @Transaction
    suspend fun recordListen(listen: ListenEntity) {
        insertListen(listen)
        growListen(listen.trackId, listen.startedAt, listen.listenedMs, listen.isPlay, listen.heardShare, listen.isSkipped)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertListen(listen: ListenEntity)

    @Query(
        """
        UPDATE listens SET listenedMs = MAX(listenedMs, :listenedMs), isPlay = MAX(isPlay, :isPlay),
            heardShare = MAX(heardShare, :heardShare), isSkipped = MAX(isSkipped, :isSkipped)
        WHERE trackId = :trackId AND startedAt = :startedAt
        """,
    )
    suspend fun growListen(trackId: Long, startedAt: Long, listenedMs: Long, isPlay: Boolean, heardShare: Float, isSkipped: Boolean)

    @Query("SELECT * FROM listens ORDER BY startedAt")
    fun observeListens(): Flow<List<ListenEntity>>

    /** The songs heard from [since] on, oldest first - what taste is learned from. */
    @Query("SELECT * FROM listens WHERE isVideo = 0 AND startedAt >= :since ORDER BY startedAt")
    fun observeSongListens(since: Long): Flow<List<ListenEntity>>

    @Query(
        """
        SELECT s.trackId AS trackId, s.playCount AS playCount, t.isVideo AS isVideo FROM play_stats s
        INNER JOIN tracks t ON t.id = s.trackId WHERE s.playCount > 0
        """,
    )
    fun observeUndatedPlays(): Flow<List<UndatedPlays>>

    /** "Recent" - what was played last, most recent first; a track taken out of it, by [forgetLastPlayed], is not. */
    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN play_stats s ON s.trackId = t.id
        WHERE s.lastPlayedAt > 0
        ORDER BY s.lastPlayedAt DESC
        """,
    )
    fun observeRecentlyPlayed(): Flow<List<TrackEntity>>

    /** "Your top" - every track played, videos among them where [includesVideos]. */
    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN $PLAYS p ON p.trackId = t.id
        LEFT JOIN play_stats s ON s.trackId = t.id
        WHERE p.plays > 0 AND (:includesVideos OR t.isVideo = 0)
        ORDER BY p.plays DESC, s.lastPlayedAt DESC
        """,
    )
    fun observeMostPlayed(includesVideos: Boolean): Flow<List<TrackEntity>>

    /** Erases every listen. The plays from before dates were kept stay. */
    @Transaction
    suspend fun clear() {
        clearListens()
        forgetEveryLastPlayed()
    }

    @Query("DELETE FROM listens")
    suspend fun clearListens()

    @Query("UPDATE play_stats SET lastPlayedAt = 0")
    suspend fun forgetEveryLastPlayed()

    /** Takes [trackIds] out of "Recent", their plays kept - the next time one starts playing puts it back. */
    @Query("UPDATE play_stats SET lastPlayedAt = 0 WHERE trackId IN (:trackIds)")
    suspend fun forgetLastPlayed(trackIds: List<Long>)

    /** Takes [trackIds] out of "Your top": their plays gone, the time listened to them kept. */
    @Transaction
    suspend fun resetPlays(trackIds: List<Long>) {
        resetUndatedPlays(trackIds)
        uncountListens(trackIds)
    }

    @Query("UPDATE play_stats SET playCount = 0 WHERE trackId IN (:trackIds)")
    suspend fun resetUndatedPlays(trackIds: List<Long>)

    @Query("UPDATE listens SET isPlay = 0 WHERE trackId IN (:trackIds)")
    suspend fun uncountListens(trackIds: List<Long>)

    @Query(
        """
        SELECT COUNT(*) AS trackCount, COALESCE(SUM(t.isVideo), 0) AS videoCount FROM $PLAYS p
        INNER JOIN tracks t ON t.id = p.trackId
        WHERE p.plays > 0 AND (:includesVideos OR t.isVideo = 0)
        """,
    )
    fun observeMostPlayedCount(includesVideos: Boolean): Flow<MostPlayedCount>
}
