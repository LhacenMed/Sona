package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.lhacenmed.sona.core.database.entity.ArtistPictureEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtistPictureDao {

    @Query("SELECT * FROM artist_pictures")
    fun observeAll(): Flow<List<ArtistPictureEntity>>

    @Query("SELECT * FROM artist_pictures")
    suspend fun getAll(): List<ArtistPictureEntity>

    @Query("SELECT * FROM artist_pictures WHERE artistId = :artistId")
    suspend fun get(artistId: Long): ArtistPictureEntity?

    @Upsert
    suspend fun upsert(picture: ArtistPictureEntity)

    @Query("DELETE FROM artist_pictures WHERE artistId = :artistId")
    suspend fun delete(artistId: Long)
}
