package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query

@Dao
interface VideoBookmarkDao {

    @Query("SELECT positionMs FROM video_bookmarks WHERE trackId = :trackId ORDER BY positionMs")
    suspend fun get(trackId: Long): List<Long>

    /** Marks [positionMs] in [trackId] - nothing for a track the library no longer holds, taken out as it played. */
    @Query("INSERT OR REPLACE INTO video_bookmarks (trackId, positionMs) SELECT id, :positionMs FROM tracks WHERE id = :trackId")
    suspend fun save(trackId: Long, positionMs: Long)

    @Query("DELETE FROM video_bookmarks WHERE trackId = :trackId AND positionMs = :positionMs")
    suspend fun delete(trackId: Long, positionMs: Long)
}
