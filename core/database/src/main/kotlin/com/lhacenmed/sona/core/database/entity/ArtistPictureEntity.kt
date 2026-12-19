package com.lhacenmed.sona.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The picture found for an artist: [uri] is the app's own copy of the one at [sourceUrl], both null where none was found.
 * One the user chose has no [sourceUrl] - see [isChosen].
 * Looked for again once [checkedAt], in milliseconds, is long enough ago. No foreign key reaches the artist: its id is made
 * from its name, so the picture is still its own when the artist leaves the library and comes back.
 */
@Entity(tableName = "artist_pictures")
data class ArtistPictureEntity(
    @PrimaryKey val artistId: Long,
    val uri: String?,
    val sourceUrl: String?,
    val checkedAt: Long,
) {
    val isChosen: Boolean get() = uri != null && sourceUrl == null
}
