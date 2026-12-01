package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.lhacenmed.sona.core.database.entity.ReplayHeatmapEntity

@Dao
interface ReplayHeatmapDao {

    @Query("SELECT * FROM replay_heatmaps WHERE trackId = :trackId")
    suspend fun get(trackId: Long): ReplayHeatmapEntity?

    /** Keeps [trackId]'s heatmap - nothing for a track the library no longer holds, taken out as it played. */
    @Query(
        "INSERT OR REPLACE INTO replay_heatmaps (trackId, durationMs, playedMs) " +
            "SELECT id, :durationMs, :playedMs FROM tracks WHERE id = :trackId",
    )
    suspend fun save(trackId: Long, durationMs: Long, playedMs: ByteArray)
}
