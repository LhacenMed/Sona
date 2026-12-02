package com.lhacenmed.sona.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

/**
 * One time a track was played: when it started, where the user's clock stood then ([utcOffsetSeconds], which says what day and
 * hour it was), how long it really played, whether that was long enough to be a play - see
 * `PlayHistoryRecorder` - and what it says of the user's taste: the share of the track heard ([heardShare], 0 to 1), whether the user
 * asked for it rather than it coming up by itself ([isChosen]), and whether they skipped on from it ([isSkipped]).
 *
 * With no foreign key on purpose: a deleted file's listens stay part of the time listened.
 */
@Entity(tableName = "listens", primaryKeys = ["trackId", "startedAt"], indices = [Index("startedAt")])
data class ListenEntity(
    val trackId: Long,
    val startedAt: Long,
    val utcOffsetSeconds: Int,
    val listenedMs: Long,
    val isPlay: Boolean,
    val isVideo: Boolean,
    @ColumnInfo(defaultValue = "0") val heardShare: Float,
    @ColumnInfo(defaultValue = "0") val isChosen: Boolean,
    @ColumnInfo(defaultValue = "0") val isSkipped: Boolean,
)
