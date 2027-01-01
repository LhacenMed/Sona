package com.lhacenmed.sona.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A user-ordered list of tracks.
 *
 * Favorites is one of these rather than a flag on a track, because everything a playlist can do -
 * reorder by dragging, take a whole folder, export to M3U - is something favorites has to do too.
 * As a column it would have needed each of those actions to carry an "unless it's favorites"
 * branch; as a row it simply is a playlist, and there is one code path.
 *
 * [isBuiltIn] marks the ones the app owns rather than the user: they cannot be renamed or deleted,
 * because the heart button needs somewhere to write. Kept as a column rather than a reserved id, so
 * a user playlist can never collide with one and need displacing.
 *
 * The cover is [coverSource], with [coverTrackId] or [coverImageUri] for the sources that name one, and [coverShuffle] and [coverTrackIds] for a
 * collage shuffled.
 * The track is not a foreign key: a track that leaves the library - an unmounted card - falls back
 * to its first one while it is gone, and is the cover again once it is back.
 *
 * [isPinned] holds it above the rest of the playlists whatever they are sorted by, and [position] is its place in the
 * order the user dragged the playlists into - null for one made since, placed as a new one is: see `Arrangement`.
 *
 * [isGrouped] has its songs and videos stand as one row in the library's Songs and Videos. [downloadKey] is the playlist or
 * channel it was downloaded as - see `DownloadBatch` - which what is downloaded of it later joins by; null for one made by hand.
 * [isChannel] tells the two apart - see `MARK_CHANNELS`.
 *
 * [folder] is the folder it was put in, by its name: a folder is there for as long as it holds a playlist.
 */
@Entity(
    tableName = "playlists",
    indices = [Index(value = ["name"], unique = true)],
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isBuiltIn: Boolean = false,
    val createdAt: Long,
    /** When the playlist last changed - made, edited, or its tracks added, removed or moved. */
    val modifiedAt: Long,
    @ColumnInfo(defaultValue = "STACKED") val coverSource: PlaylistCoverSource = PlaylistCoverSource.STACKED,
    val coverTrackId: Long? = null,
    val coverImageUri: String? = null,
    @ColumnInfo(defaultValue = "0") val isPinned: Boolean = false,
    val position: Int? = null,
    @ColumnInfo(defaultValue = "0") val isGrouped: Boolean = false,
    val downloadKey: String? = null,
    @ColumnInfo(defaultValue = "0") val isChannel: Boolean = false,
    val folder: String? = null,
    @ColumnInfo(defaultValue = "0") val coverShuffle: Int = 0,
    @ColumnInfo(defaultValue = "") val coverTrackIds: List<Long> = emptyList(),
)

/** Where a playlist's cover comes from - stored by name, the collages by their `CollageLayout`'s. */
enum class PlaylistCoverSource {
    STACKED,
    SCATTERED,
    FRAMED,
    GRID,
    SLANTED,
    FIRST_TRACK,
    LAST_TRACK,
    TRACK,
    IMAGE,
}
