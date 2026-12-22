package com.lhacenmed.sona.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.lhacenmed.sona.core.database.entity.OnlineHeatmapEntity
import com.lhacenmed.sona.core.database.entity.VideoChapterEntity
import com.lhacenmed.sona.core.database.entity.VideoExtraReadEntity

/** A video the library holds: the track it is kept as, and where its file is. */
data class LibraryVideo(val id: Long, val path: String)

/** What the library keeps of what each video's file carries of its site - written as each file is read, see `VideoExtras`. */
@Dao
interface VideoExtrasDao {

    /**
     * Every video the library holds, by the track it is kept as - which, for a file moved or copied, is the track it was kept
     * as before, not the one the scan found it as.
     */
    @Query("SELECT id, path FROM tracks WHERE isVideo = 1")
    suspend fun videos(): List<LibraryVideo>

    /** Every video read, by its track, with how its file stood. */
    @Query("SELECT * FROM video_extra_reads")
    suspend fun reads(): List<VideoExtraReadEntity>

    /**
     * Keeps what the file of the track [trackId] carries - in place of what it carried before - as read at [signature]; nothing
     * for a track the library no longer holds, taken out while its file was read.
     */
    @Transaction
    suspend fun keep(trackId: Long, signature: Long, heatmap: OnlineHeatmapEntity?, chapters: List<VideoChapterEntity>) {
        if (!holdsTrack(trackId)) return
        deleteHeatmap(trackId)
        heatmap?.let { upsertHeatmap(it) }
        keepChapters(trackId, chapters)
        upsertRead(VideoExtraReadEntity(trackId, signature))
    }

    /** Keeps [chapters] as those of the track [trackId], in place of what it had - nothing for one the library no longer holds. */
    @Transaction
    suspend fun keepChapters(trackId: Long, chapters: List<VideoChapterEntity>) {
        if (!holdsTrack(trackId)) return
        deleteChapters(trackId)
        insertChapters(chapters)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM tracks WHERE id = :trackId)")
    suspend fun holdsTrack(trackId: Long): Boolean

    @Query("DELETE FROM online_heatmaps WHERE trackId = :trackId")
    suspend fun deleteHeatmap(trackId: Long)

    @Upsert
    suspend fun upsertHeatmap(heatmap: OnlineHeatmapEntity)

    @Query("DELETE FROM video_chapters WHERE trackId = :trackId")
    suspend fun deleteChapters(trackId: Long)

    @Upsert
    suspend fun insertChapters(chapters: List<VideoChapterEntity>)

    @Upsert
    suspend fun upsertRead(read: VideoExtraReadEntity)
}
