package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** Two tracks the user said are not the same, however alike: never offered as copies again. [firstId] is the lower of the two. */
@Entity(
    tableName = "different_tracks",
    primaryKeys = ["firstId", "secondId"],
    indices = [Index("secondId")],
    foreignKeys = [
        ForeignKey(entity = TrackEntity::class, parentColumns = ["id"], childColumns = ["firstId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TrackEntity::class, parentColumns = ["id"], childColumns = ["secondId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class DifferentTracksEntity(val firstId: Long, val secondId: Long)
