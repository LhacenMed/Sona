package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * A video watched - played to its end, or marked so by hand - as of [watchedAt]. A video with no row is unwatched. Kept
 * apart from where it was left, which starting it again changes: being watched does not.
 */
@Entity(
    tableName = "watched_videos",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class WatchedVideoEntity(
    @PrimaryKey val trackId: Long,
    val watchedAt: Long,
)
