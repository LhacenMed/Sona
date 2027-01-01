package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.lhacenmed.sona.core.database.entity.FileTagsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FileTagsDao {

    @Query("SELECT * FROM file_tags")
    suspend fun getAll(): List<FileTagsEntity>

    /** Those that say nothing of what they are. */
    @Query("SELECT * FROM file_tags WHERE isNamed = 0")
    fun observeUnnamed(): Flow<List<FileTagsEntity>>

    @Upsert
    suspend fun upsertAll(tags: List<FileTagsEntity>)

    @Query("DELETE FROM file_tags WHERE path IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>)
}
