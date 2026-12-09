package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.Index

/**
 * Something the user did to a song that says how they feel about it - favorited it, queued it to play next - at [at]: its
 * [kind] by name, as `TasteSignal` names it, and its [strength], less where one action took many songs. Never changed once
 * written; taste is learned from these and from listens alike.
 *
 * With no foreign key, as listens: a song gone takes nothing of what was learned.
 */
@Entity(tableName = "taste_signals", primaryKeys = ["trackId", "at", "kind"], indices = [Index("at")])
data class TasteSignalEntity(
    val trackId: Long,
    val at: Long,
    val kind: String,
    val strength: Float,
)
