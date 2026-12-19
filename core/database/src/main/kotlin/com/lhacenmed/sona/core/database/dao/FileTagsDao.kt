package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.lhacenmed.sona.core.database.entity.FileTagsEntity

@Dao
interface FileTagsDao {

    @Query("SELECT * FROM file_tags")
    suspend fun getAll(): List<FileTagsEntity>

    @Upsert
    suspend fun upsertAll(tags: List<FileTagsEntity>)

    @Query("DELETE FROM file_tags WHERE path IN (:paths)")
    suspend fun deleteByPaths(paths: List<String>)
}
