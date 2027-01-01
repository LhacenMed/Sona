package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * What the file at [path] sounds like, and a video looks like, as it was at [signature], its last change and size - see `SoundPrint`
 * and `PicturePrint`. A cache, as `MediaHashEntity` is: each file is listened to once, and again only once it changes. Empty for
 * one that cannot be read, so it is not tried again either; [picture] null until two videos sounding alike are looked at.
 */
@Entity(tableName = "sound_prints")
class SoundPrintEntity(
    @PrimaryKey val path: String,
    val signature: Long,
    val sound: ByteArray,
    val picture: ByteArray? = null,
)
