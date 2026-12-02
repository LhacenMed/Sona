package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchedVideoDao {

    @Query("SELECT trackId FROM watched_videos")
    fun observeIds(): Flow<List<Long>>

    /** Marks [trackIds] watched as of [watchedAt] - each keeping the moment it was first, and none the library no longer holds. */
    @Query("INSERT OR IGNORE INTO watched_videos (trackId, watchedAt) SELECT id, :watchedAt FROM tracks WHERE id IN (:trackIds)")
    suspend fun insert(trackIds: Collection<Long>, watchedAt: Long)

    @Query("DELETE FROM watched_videos WHERE trackId IN (:trackIds)")
    suspend fun delete(trackIds: Collection<Long>)
}
