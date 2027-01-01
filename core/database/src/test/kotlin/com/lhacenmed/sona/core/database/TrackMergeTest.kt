package com.lhacenmed.sona.core.database

import androidx.room.Room
import com.lhacenmed.sona.core.database.entity.PlaylistEntity
import com.lhacenmed.sona.core.database.entity.PlaylistTrackEntity
import com.lhacenmed.sona.core.database.entity.TrackEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A copy deleted in a clean-up leaves all it had to the one kept. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TrackMergeTest {

    private val database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), SonaDatabase::class.java).allowMainThreadQueries().build()

    @After
    fun close() = database.close()

    private fun track(id: Long) = TrackEntity(
        id = id, mediaStoreId = id, title = "Song", artist = "", artistId = 1, album = "", albumId = 1, genre = null, genreId = null, path = "/$id.mp3",
        folderPath = "/", durationMs = 1, trackNumber = null, discNumber = null, year = null, dateAddedSeconds = 1, coverArtUri = null,
        isManuallyScanned = false, isVideo = false, artistIds = emptyList(), width = 0, height = 0, sizeBytes = 1, genreIds = emptyList(),
    )

    private fun plays() = runBlocking { database.playStatsDao().observePlays().first().associate { it.trackId to it.plays } }

    private fun played(id: Long, count: Int) =
        database.openHelper.writableDatabase.execSQL("INSERT INTO play_stats (trackId, playCount, lastPlayedAt) VALUES ($id, $count, $count)")

    @Test
    fun `its places in playlists and its plays go to the one kept`() = runBlocking {
        val playlists = database.playlistDao()
        database.trackDao().upsertAll(listOf(track(1), track(2), track(3)))
        val (onlyCopy, both) = listOf("only the copy", "both").map { playlists.insert(PlaylistEntity(name = it, createdAt = 1, modifiedAt = 1)) }
        playlists.insertMemberships(
            listOf(PlaylistTrackEntity(onlyCopy, 1, 1), PlaylistTrackEntity(onlyCopy, 3, 2), PlaylistTrackEntity(both, 1, 1), PlaylistTrackEntity(both, 2, 2)),
        )
        played(1, 5)
        played(2, 3)

        database.trackMoveDao().merge(fromTrackId = 1, toTrackId = 2)
        database.openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id = 1")

        val rows = database.openHelper.readableDatabase.query("SELECT playlistId, trackId FROM playlist_tracks ORDER BY playlistId, trackId").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getLong(1)) }
        }
        assertEquals(listOf(onlyCopy to 2L, onlyCopy to 3L, both to 2L), rows)
        assertEquals(mapOf(2L to 8), plays())
    }

    @Test
    fun `one never played takes the copy's plays`() = runBlocking {
        database.trackDao().upsertAll(listOf(track(1), track(2)))
        played(1, 5)
        database.trackMoveDao().merge(fromTrackId = 1, toTrackId = 2)
        database.openHelper.writableDatabase.execSQL("DELETE FROM tracks WHERE id = 1")
        assertEquals(mapOf(2L to 5), plays())
    }
}
