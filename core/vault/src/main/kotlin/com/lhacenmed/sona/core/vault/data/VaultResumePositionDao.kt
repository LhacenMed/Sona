package com.lhacenmed.sona.core.vault.data

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultResumePositionDao {

    @Query("SELECT * FROM vault_resume_positions")
    suspend fun getAll(): List<VaultResumePosition>

    @Query("SELECT * FROM vault_resume_positions")
    fun observeAll(): Flow<List<VaultResumePosition>>

    /** Keeps [positionMs] as where [itemId] was left - nothing for an item no longer in the folder, taken out as it played. */
    @Query("INSERT OR REPLACE INTO vault_resume_positions (itemId, positionMs) SELECT id, :positionMs FROM vault_items WHERE id = :itemId")
    suspend fun save(itemId: Long, positionMs: Long)

    @Query("DELETE FROM vault_resume_positions WHERE itemId = :itemId")
    suspend fun delete(itemId: Long)
}
