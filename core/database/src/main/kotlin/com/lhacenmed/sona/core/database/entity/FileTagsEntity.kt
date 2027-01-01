package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

/**
 * What is read from the file at [path] itself, as it stood at [signature], its last change and size: the year, as MediaStore
 * reads a date only as a bare year, and the album's artist, which MediaStore lists albums without. Each is null for a file
 * that does not say.
 *
 * Read again only once the file changes, so a file is opened for it once, not on every scan - see `FileTags`.
 */
@Entity(tableName = "file_tags")
data class FileTagsEntity(
    @PrimaryKey val path: String,
    val signature: Long,
    val year: Int?,
    val albumArtist: String?,
    /** Whether the file says anything of what it is: a title, an artist, an album or a picture of its own. */
    @ColumnInfo(defaultValue = "1") val isNamed: Boolean = true,
    /** How its sound is kept, 0 where that is not known: samples a second, channels, and kilobits a second. */
    @ColumnInfo(defaultValue = "0") val sampleRate: Int = 0,
    @ColumnInfo(defaultValue = "0") val channels: Int = 0,
    @ColumnInfo(defaultValue = "0") val bitrate: Int = 0,
)
