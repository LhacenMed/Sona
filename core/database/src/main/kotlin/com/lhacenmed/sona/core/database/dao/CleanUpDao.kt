package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.lhacenmed.sona.core.database.entity.DifferentTracksEntity
import com.lhacenmed.sona.core.database.entity.HiddenRecordingEntity
import com.lhacenmed.sona.core.database.entity.SoundPrintEntity
import kotlinx.coroutines.flow.Flow

/** What finding copies and recordings keeps - see `DuplicateFinder` and `Recordings`. */
@Dao
interface CleanUpDao {

    @Query("SELECT * FROM sound_prints WHERE path IN (:paths)")
    suspend fun soundPrints(paths: List<String>): List<SoundPrintEntity>

    @Upsert
    suspend fun upsert(print: SoundPrintEntity)

    @Query("UPDATE OR REPLACE sound_prints SET path = :toPath WHERE path = :fromPath")
    suspend fun movePrint(fromPath: String, toPath: String)

    @Query("DELETE FROM sound_prints WHERE path IN (:paths)")
    suspend fun deletePrints(paths: List<String>)

    @Query("SELECT * FROM different_tracks")
    suspend fun differentTracks(): List<DifferentTracksEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDifferent(rows: List<DifferentTracksEntity>)

    @Query("SELECT * FROM hidden_recordings ORDER BY title COLLATE NOCASE")
    fun observeHiddenRecordings(): Flow<List<HiddenRecordingEntity>>

    @Query("SELECT * FROM hidden_recordings")
    suspend fun hiddenRecordings(): List<HiddenRecordingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHiddenRecordings(rows: List<HiddenRecordingEntity>)

    @Query("DELETE FROM hidden_recordings")
    suspend fun clearHiddenRecordings()

    @Transaction
    suspend fun replaceHiddenRecordings(rows: List<HiddenRecordingEntity>) {
        clearHiddenRecordings()
        insertHiddenRecordings(rows)
    }
}
