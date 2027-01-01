package com.lhacenmed.sona.core.database

import androidx.room.Room
import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.database.entity.PlaylistEntity
import com.lhacenmed.sona.core.database.entity.PlaylistTrackEntity
import com.lhacenmed.sona.core.database.entity.toEntity
import com.lhacenmed.sona.core.model.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PickedCoversQueryTest {

    private fun track(id: Long) = Track(
        id = id, mediaStoreId = id, title = "Song $id", artist = "Artist", artistId = 1, album = "Album", albumId = 0, genre = null, genreId = null,
        path = "/music/$id.mp3", folderPath = "/music", durationMs = 1, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = 1, coverArtUri = "content://cover/$id", isManuallyScanned = false, isVideo = false,
    ).toEntity()

    @Test
    fun `the covers picked are read with their playlist, and only while it holds them`() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), SonaDatabase::class.java).build()
        try {
            // 1 and 12 are not to be taken for one another.
            database.trackDao().upsertAll(listOf(track(1), track(2), track(12), track(-7)))
            val dao = database.playlistDao()
            val picked = dao.insert(PlaylistEntity(name = "Picked", createdAt = 1, modifiedAt = 1))
            val other = dao.insert(PlaylistEntity(name = "Other", createdAt = 1, modifiedAt = 1))
            for (playlist in listOf(picked, other)) dao.addTracks(playlist, listOf(2L, 12L, -7L).map { PlaylistTrackEntity(playlist, it, addedAt = 1) }, 1)
            dao.edit(picked, "Picked", PlaylistCoverSource.STACKED, null, null, coverShuffle = 0, coverTrackIds = listOf(12, 1, -7), editedAt = 2)

            val rows = dao.observeAll().first().associateBy { it.name }
            assertEquals(listOf(12L, 1L, -7L), rows.getValue("Picked").coverTrackIds)
            assertEquals(setOf("12 content://cover/12", "-7 content://cover/-7"), rows.getValue("Picked").coverTrackArtUris?.lines()?.toSet())
            assertEquals(3, rows.getValue("Picked").trackCount)
            assertNull(rows.getValue("Other").coverTrackArtUris)
            assertEquals(3, dao.observeCoverArt().first().count { it.playlistId == other })

            database.trackMoveDao().movePickedCovers(fromTrackId = 1, toTrackId = 2)
            assertEquals(listOf(12L, 2L, -7L), dao.observeAll().first().first { it.name == "Picked" }.coverTrackIds)
        } finally {
            database.close()
        }
    }
}
