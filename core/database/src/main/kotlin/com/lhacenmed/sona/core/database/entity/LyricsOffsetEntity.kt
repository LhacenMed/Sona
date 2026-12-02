package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/** How far a track's lyrics were shifted against its sound. A track whose lyrics are not has no row. */
@Entity(
    tableName = "lyrics_offsets",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class LyricsOffsetEntity(
    @PrimaryKey val trackId: Long,
    val offsetMs: Int,
)
