package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import com.lhacenmed.sona.core.database.entity.ResumePositionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ResumePositionDao {

    @Query("SELECT * FROM resume_positions")
    suspend fun getAll(): List<ResumePositionEntity>

    @Query("SELECT * FROM resume_positions")
    fun observeAll(): Flow<List<ResumePositionEntity>>

    /** Keeps [positionMs] as where [trackId] was left - nothing for a track the library no longer holds, taken out as it played. */
    @Query("INSERT OR REPLACE INTO resume_positions (trackId, positionMs) SELECT id, :positionMs FROM tracks WHERE id = :trackId")
    suspend fun save(trackId: Long, positionMs: Long)

    @Query("DELETE FROM resume_positions WHERE trackId = :trackId")
    suspend fun delete(trackId: Long)
}
