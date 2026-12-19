package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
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
)
