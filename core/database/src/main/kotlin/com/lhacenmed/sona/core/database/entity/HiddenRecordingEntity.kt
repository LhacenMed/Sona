package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.lhacenmed.sona.core.model.HiddenRecording
import com.lhacenmed.sona.core.model.RecordingReason

/** A recording the last scan left out of the library - see [HiddenRecording] - and why. */
@Entity(tableName = "hidden_recordings")
data class HiddenRecordingEntity(
    @PrimaryKey val path: String,
    val mediaStoreId: Long,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val reason: RecordingReason,
)

fun HiddenRecordingEntity.toDomain() = HiddenRecording(path, mediaStoreId, title, durationMs, sizeBytes, reason)

fun HiddenRecording.toEntity() = HiddenRecordingEntity(path, mediaStoreId, title, durationMs, sizeBytes, reason)
