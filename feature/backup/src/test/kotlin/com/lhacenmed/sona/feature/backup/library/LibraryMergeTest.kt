package com.lhacenmed.sona.feature.backup.library

import com.lhacenmed.sona.core.database.entity.ArrangementEntity
import com.lhacenmed.sona.core.database.entity.LyricsOffsetEntity
import com.lhacenmed.sona.core.database.entity.PlayStatsEntity
import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.database.entity.PlaylistEntity
import com.lhacenmed.sona.core.model.sort.SortableList
import com.lhacenmed.sona.feature.backup.BackedUpArrangement
import com.lhacenmed.sona.feature.backup.BackedUpArtistPicture
import com.lhacenmed.sona.feature.backup.BackedUpFavoriteCollection
import com.lhacenmed.sona.feature.backup.BackedUpLyricsOffset
import com.lhacenmed.sona.feature.backup.BackedUpPlayStats
import com.lhacenmed.sona.feature.backup.BackedUpPlaylist
import com.lhacenmed.sona.feature.backup.BackedUpPlaylistTrack
import com.lhacenmed.sona.feature.backup.BackedUpReplayHeatmap
import com.lhacenmed.sona.feature.backup.BackedUpVideoSubtitle
import com.lhacenmed.sona.feature.backup.BackupLibrary
import com.lhacenmed.sona.feature.backup.BackedUpWatchedVideo
import com.lhacenmed.sona.feature.backup.BackedUpVideoBookmark
import com.lhacenmed.sona.core.database.entity.VideoBookmarkEntity
import com.lhacenmed.sona.core.database.entity.WatchedVideoEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryMergeTest {

    private val trackIds = mapOf("/m/a.mp3" to 1L, "/m/b.mp3" to 2L)

    private fun playlist(id: Long, name: String, vararg paths: String, coverSource: PlaylistCoverSource = PlaylistCoverSource.STACKED, coverImage: String? = null) =
        BackedUpPlaylist(
            id = id,
            name = name,
            isBuiltIn = false,
            createdAt = 10L,
            modifiedAt = 20L,
            coverSource = coverSource,
            coverTrackPath = null,
            coverImage = coverImage,
            tracks = paths.map { BackedUpPlaylistTrack(it, addedAt = 30L) },
        )

    private fun backup(
        playlists: List<BackedUpPlaylist> = emptyList(),
        favorites: List<BackedUpFavoriteCollection> = emptyList(),
        arrangements: List<BackedUpArrangement> = emptyList(),
        playStats: List<BackedUpPlayStats> = emptyList(),
    ) = BackupLibrary(playlists, favorites, arrangements, playStats, resumePositions = emptyList(), media = emptyList())

    private fun local(playlists: List<PlaylistEntity> = emptyList(), playStats: List<PlayStatsEntity> = emptyList()) =
        LocalLibrary(playlists, arrangedLists = emptySet(), playStats = playStats.associateBy { it.trackId }, resumePositionTrackIds = emptySet())

    private fun localPlaylist(id: Long, name: String) = PlaylistEntity(id = id, name = name, createdAt = 0L, modifiedAt = 0L)

    @Test
    fun `a playlist of the same name is merged into the device's, keeping its id`() {
        val plan = planLibraryMerge(backup(listOf(playlist(7, "Road", "/m/a.mp3"))), local(listOf(localPlaylist(3, "Road"))), trackIds::get)

        assertEquals(emptyList<NewPlaylist>(), plan.newPlaylists)
        assertEquals(mapOf(7L to 3L), plan.playlistIds)
        assertEquals(listOf(3L to 1L), plan.playlistTracks.map { it.playlistId to it.trackId })
    }

    @Test
    fun `a playlist the device has takes the backup's cover only while its own is still the default`() {
        val backedUp = playlist(1, "Favorites", coverSource = PlaylistCoverSource.LAST_TRACK)
        val fresh = planLibraryMerge(backup(listOf(backedUp)), local(listOf(localPlaylist(1, "Favorites"))), trackIds::get)
        assertEquals(listOf(PlaylistCover(1L, PlaylistCoverSource.LAST_TRACK, null, null)), fresh.playlistCovers)

        val collage = backedUp.copy(coverSource = PlaylistCoverSource.GRID, coverShuffle = 7)
        val withCollage = planLibraryMerge(backup(listOf(collage)), local(listOf(localPlaylist(1, "Favorites"))), trackIds::get)
        assertEquals(listOf(PlaylistCover(1L, PlaylistCoverSource.GRID, null, null, shuffle = 7)), withCollage.playlistCovers)

        // The covers picked for it come back by their files, in their order - less one this device does not have.
        val picked = backedUp.copy(coverSource = PlaylistCoverSource.STACKED, coverTrackPaths = listOf("/m/b.mp3", "/m/gone.mp3", "/m/a.mp3"))
        val withPicked = planLibraryMerge(backup(listOf(picked)), local(listOf(localPlaylist(1, "Favorites"))), trackIds::get)
        assertEquals(listOf(PlaylistCover(1L, PlaylistCoverSource.STACKED, null, null, trackIds = listOf(2L, 1L))), withPicked.playlistCovers)

        val chosen = localPlaylist(1, "Favorites").copy(coverSource = PlaylistCoverSource.FIRST_TRACK)
        assertEquals(emptyList<PlaylistCover>(), planLibraryMerge(backup(listOf(backedUp)), local(listOf(chosen)), trackIds::get).playlistCovers)
    }

    @Test
    fun `a new playlist keeps its id where free, and takes a new one where not`() {
        val plan = planLibraryMerge(
            backup(listOf(playlist(3, "Road"), playlist(5, "Gym"))),
            local(listOf(localPlaylist(3, "Mine"))),
            trackIds::get,
        )

        assertEquals(mapOf(3L to 6L, 5L to 5L), plan.playlistIds)
    }

    @Test
    fun `a track this device lacks is left out`() {
        val plan = planLibraryMerge(backup(listOf(playlist(7, "Road", "/m/a.mp3", "/m/gone.mp3"))), local(), trackIds::get)

        assertEquals(listOf(1L), plan.playlistTracks.map { it.trackId })
    }

    @Test
    fun `a cover image the backup could not carry falls back to the playlist's tracks`() {
        val plan = planLibraryMerge(backup(listOf(playlist(7, "Road", coverSource = PlaylistCoverSource.IMAGE))), local(), trackIds::get)

        assertEquals(PlaylistCoverSource.STACKED, plan.newPlaylists.single().playlist.coverSource)
    }

    @Test
    fun `play counts take the higher, never the sum`() {
        val plan = planLibraryMerge(
            backup(playStats = listOf(BackedUpPlayStats("/m/a.mp3", playCount = 4, lastPlayedAt = 100L))),
            local(playStats = listOf(PlayStatsEntity(trackId = 1L, playCount = 9, lastPlayedAt = 50L))),
            trackIds::get,
        )

        assertEquals(listOf(PlayStatsEntity(1L, playCount = 9, lastPlayedAt = 100L)), plan.playStats)
    }

    @Test
    fun `favorites and orders follow their playlist to its id here`() {
        val plan = planLibraryMerge(
            backup(
                playlists = listOf(playlist(7, "Road")),
                favorites = listOf(BackedUpFavoriteCollection("playlist:7", favoritedAt = 1L), BackedUpFavoriteCollection("album:42", favoritedAt = 1L)),
                arrangements = listOf(BackedUpArrangement(SortableList.PLAYLIST_TRACKS, "7", "/m/b.mp3", position = 0)),
            ),
            local(listOf(localPlaylist(7, "Taken"), localPlaylist(3, "Road"))),
            trackIds::get,
        )

        assertEquals(listOf("playlist:3", "album:42"), plan.favoriteCollections.map { it.collection })
        assertEquals(listOf(ArrangementEntity(SortableList.PLAYLIST_TRACKS, "3", 2L, 0)), plan.arrangements)
    }

    @Test
    fun `a video's subtitle comes from the backup only where the device has none, and only for a video it has`() {
        val here = BackedUpVideoSubtitle("/m/a.mp3", attachedName = "a.srt", attachedFile = "1", offsetMs = 500L, choice = "attached")
        val fresh = BackedUpVideoSubtitle("/m/b.mp3", attachedName = "b.srt", attachedFile = "2", offsetMs = -100L, choice = "attached", translations = mapOf("fr" to "2.fr"))
        val absent = BackedUpVideoSubtitle("/m/gone.mp3", attachedName = "c.srt", attachedFile = "3", offsetMs = 0L, choice = null)
        val library = BackupLibrary(emptyList(), emptyList(), emptyList(), emptyList(), resumePositions = emptyList(), media = emptyList(), videoSubtitles = listOf(here, fresh, absent))
        val device = LocalLibrary(emptyList(), arrangedLists = emptySet(), playStats = emptyMap(), resumePositionTrackIds = emptySet(), videoSubtitleTrackIds = setOf(1L))

        val merged = planLibraryMerge(library, device, trackIds::get).videoSubtitles.single()

        assertEquals(2L, merged.subtitle.trackId)
        assertEquals(-100L, merged.subtitle.offsetMs)
        assertEquals("2", merged.attachedFile)
        assertEquals(mapOf("fr" to "2.fr"), merged.translations)
    }

    @Test
    fun `merging what is already merged adds nothing new`() {
        val backup = backup(
            playlists = listOf(playlist(7, "Road", "/m/a.mp3")),
            playStats = listOf(BackedUpPlayStats("/m/a.mp3", playCount = 4, lastPlayedAt = 100L)),
        )
        val first = planLibraryMerge(backup, local(), trackIds::get)
        val afterFirst = local(
            playlists = first.newPlaylists.map { it.playlist },
            playStats = first.playStats,
        )

        val second = planLibraryMerge(backup, afterFirst, trackIds::get)

        assertEquals(emptyList<NewPlaylist>(), second.newPlaylists)
        assertEquals(first.playlistIds, second.playlistIds)
        assertEquals(first.playStats, second.playStats)
    }

    @Test
    fun `a video's watching comes back where the device has none of its own`() {
        val backup = BackupLibrary(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
            replayHeatmaps = listOf(BackedUpReplayHeatmap("/m/a.mp3", durationMs = 9_000L, playedMs = "AQID")))
        val heatmap = planLibraryMerge(backup, local(), trackIds::get).replayHeatmaps.single()
        assertEquals(9_000L, heatmap.durationMs)
        assertEquals(listOf<Byte>(1, 2, 3), heatmap.playedMs.toList())

        val device = LocalLibrary(emptyList(), emptySet(), emptyMap(), emptySet(), replayHeatmapTrackIds = setOf(heatmap.trackId))
        assertEquals(0, planLibraryMerge(backup, device, trackIds::get).replayHeatmaps.size)
    }

    @Test
    fun `a new playlist keeps its pin, and its place only where the device's playlists were never arranged`() {
        val backedUp = playlist(7, "Road").copy(isPinned = true, position = 2)
        val fresh = planLibraryMerge(backup(listOf(backedUp)), local(listOf(localPlaylist(3, "Mine"))), trackIds::get).newPlaylists.single().playlist
        assertEquals(true, fresh.isPinned)
        assertEquals(2, fresh.position)

        val arranged = local(listOf(localPlaylist(3, "Mine").copy(position = 0)))
        assertEquals(null, planLibraryMerge(backup(listOf(backedUp)), arranged, trackIds::get).newPlaylists.single().playlist.position)
    }

    @Test
    fun `a video watched in the backup is watched here, once, and one this device lacks is left out`() {
        val library = backup().copy(
            watchedVideos = listOf(BackedUpWatchedVideo("/m/a.mp3", 5L), BackedUpWatchedVideo("/m/a.mp3", 6L), BackedUpWatchedVideo("/m/gone.mp4", 7L)),
        )
        assertEquals(listOf(WatchedVideoEntity(1L, 5L)), planLibraryMerge(library, local(), trackIds::get).watchedVideos)
    }

    @Test
    fun `a song's lyrics offset comes back with it, once, and one this device lacks is left out`() {
        val library = backup().copy(
            lyricsOffsets = listOf(BackedUpLyricsOffset("/m/a.mp3", -325), BackedUpLyricsOffset("/m/a.mp3", 50), BackedUpLyricsOffset("/m/gone.mp3", 75)),
        )
        assertEquals(listOf(LyricsOffsetEntity(1L, -325)), planLibraryMerge(library, local(), trackIds::get).lyricsOffsets)
    }

    @Test
    fun `a place marked in a video comes back with it, each once, and one this device lacks is left out`() {
        val library = backup().copy(
            videoBookmarks = listOf(BackedUpVideoBookmark("/m/a.mp3", 5L), BackedUpVideoBookmark("/m/a.mp3", 5L), BackedUpVideoBookmark("/m/gone.mp4", 7L)),
        )
        assertEquals(listOf(VideoBookmarkEntity(1L, 5L)), planLibraryMerge(library, local(), trackIds::get).videoBookmarks)
    }

    @Test
    fun `an artist's picture is the device's, unless only the backup's was chosen`() {
        val chosen = { id: Long -> BackedUpArtistPicture(id, sourceUrl = null) }
        val found = { id: Long -> BackedUpArtistPicture(id, sourceUrl = "https://a/$id.jpg") }
        val backup = backup().copy(artistPictures = listOf(chosen(1), found(2), chosen(3), found(4), chosen(5), found(6)))
        // 1 and 2 have none here, 3 and 4 one found, 5 and 6 one chosen.
        val local = local().copy(artistPictures = mapOf(3L to false, 4L to false, 5L to true, 6L to true))
        assertEquals(listOf(chosen(1), found(2), chosen(3)), planLibraryMerge(backup, local) { null }.artistPictures)
    }
}
