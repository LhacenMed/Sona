package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.lhacenmed.sona.core.database.ArtistIdsConverter
import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.database.entity.PlaylistEntity
import com.lhacenmed.sona.core.database.entity.PlaylistTrackEntity
import com.lhacenmed.sona.core.database.entity.TrackEntity
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.sort.SortableList
import com.lhacenmed.sona.core.model.toStorageKey
import kotlinx.coroutines.flow.Flow

/**
 * A playlist plus what the list screen shows and sorts it by beyond its name - and its cover choice,
 * with [coverTrackArtUri] the chosen track's cover, or null when that track is not in the library.
 */
data class PlaylistWithCount(
    val id: Long,
    val name: String,
    val isBuiltIn: Boolean,
    val trackCount: Int,
    /** How many of [trackCount] are videos. */
    val videoCount: Int,
    val modifiedAt: Long,
    /** When the playlist was made - when it joined the library's playlists. */
    val createdAt: Long,
    /** How long its tracks play together. */
    val durationMs: Long,
    val coverSource: PlaylistCoverSource,
    val coverTrackId: Long?,
    val coverImageUri: String?,
    val coverTrackArtUri: String?,
    val isPinned: Boolean,
    /** Its place in the playlists' hand-made order - null for one made since it was arranged. */
    val position: Int?,
    /** Whether it stands as one row in the library's Songs and Videos. */
    val isGrouped: Boolean,
    /** Whether it was made of what was downloaded, rather than by the user - and, then, whether of a channel's videos. */
    val isDownloaded: Boolean,
    val isChannel: Boolean,
    val folder: String?,
    val coverShuffle: Int,
    val coverTrackIds: List<Long>,
    /** The cover of each of [coverTrackIds] still in the playlist, a line each: its id, a space, its address. */
    val coverTrackArtUris: String?,
)

/** How much of a playlist still being downloaded is saved. */
data class PlaylistDownloadRow(val playlistId: Long, val savedCount: Int, val totalCount: Int)

/**
 * Marks the playlists of downloads that are a channel's own videos: named as whoever published them is - or, read with yt-dlp, as
 * that and the channel's tab. One rule for what is downloaded now and for what was before it was told apart.
 */
internal const val MARK_CHANNELS =
    "UPDATE playlists SET isChannel = 1 WHERE isChannel = 0 AND EXISTS (SELECT 1 FROM downloads d WHERE d.batchKey = playlists.downloadKey " +
        "AND d.uploader != '' AND d.batchTitle IN (d.uploader, d.uploader || ' - Videos', d.uploader || ' - Shorts', d.uploader || ' - Live'))"

/** A cover the playlist holds, and one of the tracks it is of. */
data class PlaylistCoverRow(
    val playlistId: Long,
    val trackId: Long,
    val coverArtUri: String,
)

/** A playlist's track, with when it was added to that playlist. */
data class PlaylistTrackRow(
    @Embedded val track: TrackEntity,
    val addedAt: Long,
)

@Dao
interface PlaylistDao {

    /**
     * Every playlist, unordered: the repository sorts them the way the user chose. A cover chosen from
     * one track is read here with the rest, so it arrives in the same emission as its playlist - and so are those a collage is picked from.
     */
    @Query(
        """
        SELECT p.id AS id, p.name AS name, p.isBuiltIn AS isBuiltIn, p.modifiedAt AS modifiedAt,
               p.createdAt AS createdAt, p.coverSource AS coverSource, p.coverTrackId AS coverTrackId,
               p.coverImageUri AS coverImageUri, ct.coverArtUri AS coverTrackArtUri,
               p.isPinned AS isPinned, p.position AS position, p.isGrouped AS isGrouped,
               p.downloadKey IS NOT NULL AS isDownloaded, p.isChannel AS isChannel, p.folder AS folder, p.coverShuffle AS coverShuffle,
               p.coverTrackIds AS coverTrackIds,
               CASE WHEN p.coverTrackIds = '' THEN NULL ELSE (
                   SELECT GROUP_CONCAT(pt2.trackId || ' ' || COALESCE(a2.coverArtUri, t2.coverArtUri), CHAR(10)) FROM playlist_tracks pt2
                   INNER JOIN tracks t2 ON t2.id = pt2.trackId
                   LEFT JOIN albums a2 ON a2.id = t2.albumId
                   WHERE pt2.playlistId = p.id AND INSTR(p.coverTrackIds, ',' || pt2.trackId || ',') > 0
               ) END AS coverTrackArtUris,
               COUNT(pt.trackId) AS trackCount, COALESCE(SUM(t.isVideo), 0) AS videoCount,
               COALESCE(SUM(t.durationMs), 0) AS durationMs
        FROM playlists p
        LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id
        LEFT JOIN tracks t ON t.id = pt.trackId
        LEFT JOIN tracks ct ON ct.id = p.coverTrackId
        GROUP BY p.id
        """,
    )
    fun observeAll(): Flow<List<PlaylistWithCount>>

    /** Of each playlist with downloads yet to be over, how many are. */
    @Query(
        """
        SELECT p.id AS playlistId, SUM(d.status = 'DONE') AS savedCount, COUNT(*) AS totalCount FROM playlists p
        INNER JOIN downloads d ON d.batchKey = p.downloadKey
        WHERE d.status != 'CANCELED'
        GROUP BY p.id
        HAVING SUM(d.status IN ('QUEUED', 'RUNNING', 'PAUSED')) > 0
        """,
    )
    fun observeDownloading(): Flow<List<PlaylistDownloadRow>>

    /** The playlists whose cover is their first or last track, which only their sorted tracks can say. */
    @Query("SELECT id FROM playlists WHERE coverSource IN ('FIRST_TRACK', 'LAST_TRACK')")
    fun observeIdsCoveredBySortedTrack(): Flow<List<Long>>

    /**
     * Every distinct cover in each playlist, which is what a playlist row composes its
     * cover from. One aggregate for every playlist rather than a query per row, so the list costs the
     * same whether there is one playlist or fifty. A track counts for its album's cover, as it does in
     * every collage - a video, on no album, for its own.
     */
    @Query(
        """
        SELECT pt.playlistId AS playlistId, MIN(t.id) AS trackId, COALESCE(a.coverArtUri, t.coverArtUri) AS coverArtUri
        FROM playlist_tracks pt
        INNER JOIN tracks t ON t.id = pt.trackId
        LEFT JOIN albums a ON a.id = t.albumId
        WHERE COALESCE(a.coverArtUri, t.coverArtUri) IS NOT NULL AND COALESCE(a.coverArtUri, t.coverArtUri) != ''
        GROUP BY pt.playlistId, COALESCE(a.coverArtUri, t.coverArtUri)
        """,
    )
    fun observeCoverArt(): Flow<List<PlaylistCoverRow>>

    /** A playlist's tracks, in the order they joined it: the repository sorts them the way the user chose. */
    @Query(
        """
        SELECT t.*, pt.addedAt AS addedAt FROM tracks t
        INNER JOIN playlist_tracks pt ON pt.trackId = t.id
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.addedAt ASC
        """,
    )
    fun observeTracks(playlistId: Long): Flow<List<PlaylistTrackRow>>

    /** Just the ids, for the heart in the player and for "is this already in the playlist". */
    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId")
    fun observeTrackIds(playlistId: Long): Flow<List<Long>>

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, modifiedAt = :modifiedAt WHERE id = :playlistId AND isBuiltIn = 0")
    suspend fun rename(playlistId: Long, name: String, modifiedAt: Long)

    /** Built-in playlists are excluded here rather than in the caller, so nothing can delete them. */
    @Query("DELETE FROM playlists WHERE id = :playlistId AND isBuiltIn = 0")
    suspend fun deleteRow(playlistId: Long): Int

    /**
     * Deletes a playlist with its hand-made order and its place in Favorites, which no foreign key reaches -
     * so a playlist later given the same id never opens in an order it did not make, nor turns up favorited.
     * Whether it was deleted.
     */
    @Transaction
    suspend fun delete(playlistId: Long): Boolean {
        if (deleteRow(playlistId) == 0) return false
        deleteArrangement(SortableList.PLAYLIST_TRACKS, playlistId.toString())
        deleteFavoriteCollection(PlaybackParent.Playlist(playlistId).toStorageKey())
        return true
    }

    @Query("DELETE FROM favorite_collections WHERE collection = :collection")
    suspend fun deleteFavoriteCollection(collection: String)

    @Query("DELETE FROM arrangements WHERE list = :list AND instanceId = :instanceId")
    suspend fun deleteArrangement(list: SortableList, instanceId: String)

    @Query("DELETE FROM arrangements WHERE list = :list AND instanceId = :instanceId AND trackId IN (:trackIds)")
    suspend fun deleteArranged(list: SortableList, instanceId: String, trackIds: List<Long>)

    @Query("SELECT coverImageUri FROM playlists WHERE id = :playlistId")
    suspend fun coverImageUri(playlistId: Long): String?

    @Query(
        "UPDATE playlists SET coverSource = :source, coverTrackId = :trackId, coverImageUri = :imageUri, " +
            "coverShuffle = :shuffle, coverTrackIds = :trackIds, modifiedAt = :modifiedAt WHERE id = :playlistId",
    )
    suspend fun setCover(
        playlistId: Long,
        source: PlaylistCoverSource,
        trackId: Long?,
        imageUri: String?,
        shuffle: Int,
        trackIds: String,
        modifiedAt: Long,
    )

    /**
     * Renames a playlist and sets its cover as one change. A built-in playlist keeps its name - see
     * [rename] - and takes the cover all the same.
     */
    @Transaction
    suspend fun edit(
        playlistId: Long,
        name: String,
        coverSource: PlaylistCoverSource,
        coverTrackId: Long?,
        coverImageUri: String?,
        coverShuffle: Int,
        coverTrackIds: List<Long>,
        editedAt: Long,
    ) {
        rename(playlistId, name, editedAt)
        setCover(playlistId, coverSource, coverTrackId, coverImageUri, coverShuffle, ArtistIdsConverter().toColumn(coverTrackIds), editedAt)
    }

    @Query("UPDATE playlists SET modifiedAt = :modifiedAt WHERE id = :playlistId")
    suspend fun setModifiedAt(playlistId: Long, modifiedAt: Long)

    @Query("UPDATE playlists SET isPinned = :pinned WHERE id IN (:playlistIds)")
    suspend fun setPinned(playlistIds: Collection<Long>, pinned: Boolean)

    @Query("UPDATE playlists SET isGrouped = :grouped WHERE id IN (:playlistIds)")
    suspend fun setGrouped(playlistIds: Collection<Long>, grouped: Boolean)

    /** The playlists made of what was downloaded. */
    @Query("SELECT id FROM playlists WHERE downloadKey IS NOT NULL")
    fun observeDownloadedIds(): Flow<List<Long>>

    /** The playlist downloaded as [key] - or, downloaded before as another, the one of its [name]. */
    @Query("SELECT id FROM playlists WHERE downloadKey = :key OR (downloadKey IS NOT NULL AND name = :name) ORDER BY downloadKey = :key DESC LIMIT 1")
    suspend fun downloadedAs(key: String, name: String): Long?

    @Query("UPDATE playlists SET downloadKey = :key WHERE id = :playlistId")
    suspend fun setDownloadKey(playlistId: Long, key: String)

    @Query(MARK_CHANNELS)
    suspend fun markChannels()

    /** Puts [playlistIds] in [folder] - or, with null, back out of any. */
    @Query("UPDATE playlists SET folder = :folder WHERE id IN (:playlistIds)")
    suspend fun setFolder(playlistIds: Collection<Long>, folder: String?)

    @Query("UPDATE playlists SET folder = :newName WHERE folder = :name")
    suspend fun renameFolder(name: String, newName: String)

    /** Those of [playlistIds] made of downloads that hold no track any longer. */
    @Query("SELECT id FROM playlists WHERE downloadKey IS NOT NULL AND id IN (:playlistIds) AND id NOT IN (SELECT playlistId FROM playlist_tracks)")
    suspend fun emptiedDownloads(playlistIds: Collection<Long>): List<Long>

    @Query("UPDATE playlists SET position = NULL")
    suspend fun clearPositions()

    @Query("UPDATE playlists SET position = :position WHERE id = :playlistId")
    suspend fun setPosition(playlistId: Long, position: Int)

    /** Makes [playlistIds] - every playlist listed, in the order a drag left them - the playlists' hand-made order. */
    @Transaction
    suspend fun arrange(playlistIds: List<Long>) {
        clearPositions()
        playlistIds.distinct().forEachIndexed { position, playlistId -> setPosition(playlistId, position) }
    }

    /** The row id of each inserted membership, or -1 for one that was already there. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMemberships(rows: List<PlaylistTrackEntity>): List<Long>

    /**
     * Adds [rows] to their playlist, as of [changedAt].
     *
     * IGNORE rather than REPLACE on conflict: a track already in the playlist keeps the place and the
     * date it has, instead of turning new because it was added again. For the same reason the
     * playlist only counts as changed when something was actually inserted.
     */
    @Transaction
    suspend fun addTracks(playlistId: Long, rows: List<PlaylistTrackEntity>, changedAt: Long) {
        if (rows.isEmpty()) return
        if (insertMemberships(rows).any { it != -1L }) setModifiedAt(playlistId, changedAt)
    }

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId IN (:trackIds)")
    suspend fun deleteMemberships(playlistId: Long, trackIds: List<Long>): Int

    /**
     * Takes [trackIds] out of the playlist, and out of its hand-made order with them, so one added
     * back later arrives as a new track rather than returning to where it once was.
     */
    @Transaction
    suspend fun removeTracks(playlistId: Long, trackIds: List<Long>, removedAt: Long) {
        if (deleteMemberships(playlistId, trackIds) == 0) return
        deleteArranged(SortableList.PLAYLIST_TRACKS, playlistId.toString(), trackIds)
        setModifiedAt(playlistId, removedAt)
    }
}
