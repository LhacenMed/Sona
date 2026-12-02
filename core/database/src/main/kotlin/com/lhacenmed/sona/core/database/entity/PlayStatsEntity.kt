package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * When a track was last played, which "Recent" is ordered by, and - in [playCount] - its plays from before listens were kept
 * with their dates. That count is never added to: every play since is a [ListenEntity].
 */
@Entity(
    tableName = "play_stats",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlayStatsEntity(
    @PrimaryKey val trackId: Long,
    val playCount: Int,
    val lastPlayedAt: Long,
)
