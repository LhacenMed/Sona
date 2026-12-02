package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.lhacenmed.sona.core.database.entity.LyricsOffsetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsOffsetDao {

    @Query("SELECT * FROM lyrics_offsets")
    fun observeAll(): Flow<List<LyricsOffsetEntity>>

    /** Keeps [offsetMs] as [trackId]'s - nothing for a track the library no longer holds, taken out as it played. */
    @Query("INSERT OR REPLACE INTO lyrics_offsets (trackId, offsetMs) SELECT id, :offsetMs FROM tracks WHERE id = :trackId")
    suspend fun save(trackId: Long, offsetMs: Int)

    @Query("DELETE FROM lyrics_offsets WHERE trackId = :trackId")
    suspend fun delete(trackId: Long)
}
