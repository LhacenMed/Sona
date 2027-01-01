package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction

/**
 * Hands everything the user made of one track to another - a copy of the same file, gone in with the track it is:
 * its playlist entries, its plays, its listens, where it was left, whether it was watched, how often each moment of it was watched - by the device and by the
 * site it came from - its chapters, its bookmarks, its lyrics' offset, its place in every hand-made order, its queue entries, and the playlist covers it is.
 * A row the new track already has is kept, and the old one goes with its track.
 */
@Dao
interface TrackMoveDao {

    @Transaction
    suspend fun move(fromTrackId: Long, toTrackId: Long) {
        movePlaylistEntries(fromTrackId, toTrackId)
        movePlayStats(fromTrackId, toTrackId)
        moveListens(fromTrackId, toTrackId)
        moveResumePosition(fromTrackId, toTrackId)
        moveWatched(fromTrackId, toTrackId)
        moveReplayHeatmap(fromTrackId, toTrackId)
        moveOnlineHeatmap(fromTrackId, toTrackId)
        moveChapters(fromTrackId, toTrackId)
        moveBookmarks(fromTrackId, toTrackId)
        moveLyricsOffset(fromTrackId, toTrackId)
        moveArrangements(fromTrackId, toTrackId)
        moveQueueItems(fromTrackId, toTrackId)
        movePlaylistCovers(fromTrackId, toTrackId)
        movePickedCovers(fromTrackId, toTrackId)
    }

    /** Adds what is counted of [fromTrackId] to [toTrackId], where both have been played: one track's plays from then on. */
    @Query(
        "UPDATE play_stats SET playCount = playCount + (SELECT playCount FROM play_stats WHERE trackId = :fromTrackId), " +
            "lastPlayedAt = MAX(lastPlayedAt, (SELECT lastPlayedAt FROM play_stats WHERE trackId = :fromTrackId)) " +
            "WHERE trackId = :toTrackId AND EXISTS (SELECT 1 FROM play_stats WHERE trackId = :fromTrackId)",
    )
    suspend fun addPlayStats(fromTrackId: Long, toTrackId: Long)

    /** Has [toTrackId], a copy of [fromTrackId] about to go, take all it has: its places in playlists, plays and the rest. */
    @Transaction
    suspend fun merge(fromTrackId: Long, toTrackId: Long) {
        addPlayStats(fromTrackId, toTrackId)
        move(fromTrackId, toTrackId)
    }

    @Query("UPDATE OR IGNORE playlist_tracks SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun movePlaylistEntries(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE play_stats SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun movePlayStats(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE listens SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveListens(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE resume_positions SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveResumePosition(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE watched_videos SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveWatched(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE replay_heatmaps SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveReplayHeatmap(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE online_heatmaps SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveOnlineHeatmap(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE video_chapters SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveChapters(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE video_bookmarks SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveBookmarks(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE lyrics_offsets SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveLyricsOffset(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE OR IGNORE arrangements SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveArrangements(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE queue_items SET trackId = :toTrackId WHERE trackId = :fromTrackId")
    suspend fun moveQueueItems(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE playlists SET coverTrackId = :toTrackId WHERE coverTrackId = :fromTrackId")
    suspend fun movePlaylistCovers(fromTrackId: Long, toTrackId: Long)

    @Query("UPDATE playlists SET coverTrackIds = REPLACE(coverTrackIds, ',' || :fromTrackId || ',', ',' || :toTrackId || ',')")
    suspend fun movePickedCovers(fromTrackId: Long, toTrackId: Long)
}
