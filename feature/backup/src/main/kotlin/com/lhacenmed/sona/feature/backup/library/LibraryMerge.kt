package com.lhacenmed.sona.feature.backup.library

import com.lhacenmed.sona.core.database.entity.ReplayHeatmapEntity
import java.util.Base64
import com.lhacenmed.sona.core.database.entity.ArrangementEntity
import com.lhacenmed.sona.core.database.entity.FavoriteCollectionEntity
import com.lhacenmed.sona.core.database.entity.ListenEntity
import com.lhacenmed.sona.core.database.entity.TasteSignalEntity
import com.lhacenmed.sona.core.database.entity.LyricsOffsetEntity
import com.lhacenmed.sona.core.database.entity.PlayStatsEntity
import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.database.entity.PlaylistEntity
import com.lhacenmed.sona.core.database.entity.PlaylistTrackEntity
import com.lhacenmed.sona.core.database.entity.ResumePositionEntity
import com.lhacenmed.sona.core.database.entity.VideoBookmarkEntity
import com.lhacenmed.sona.core.database.entity.VideoSubtitleEntity
import com.lhacenmed.sona.core.database.entity.WatchedVideoEntity
import com.lhacenmed.sona.core.model.sort.SortableList
import com.lhacenmed.sona.core.model.withRenamedPlaylist
import com.lhacenmed.sona.feature.backup.BackedUpArtistPicture
import com.lhacenmed.sona.feature.backup.BackedUpPlaylist
import com.lhacenmed.sona.feature.backup.BackupLibrary

/** What the device's library already holds, as far as merging a backup into it needs to know. */
data class LocalLibrary(
    val playlists: List<PlaylistEntity>,
    val arrangedLists: Set<Pair<SortableList, String>>,
    val playStats: Map<Long, PlayStatsEntity>,
    val resumePositionTrackIds: Set<Long>,
    val videoSubtitleTrackIds: Set<Long> = emptySet(),
    val replayHeatmapTrackIds: Set<Long> = emptySet(),
    /** The pictures artists have, by the artist's id: whether the user chose each. */
    val artistPictures: Map<Long, Boolean> = emptyMap(),
)

/**
 * What a video has no subtitle settled on yet takes from a backup, with the backup's copy of its attached file, if any,
 * and of each of its translations, by language.
 */
data class NewVideoSubtitle(
    val subtitle: VideoSubtitleEntity,
    val attachedFile: String?,
    val translations: Map<String, String> = emptyMap(),
)

/**
 * A cover a backup gives a playlist the device has already, still on its default - the built-in Favorites of a fresh
 * install, say: its [source], the track it shows, and the backup's copy of its image, for one that is an image.
 */
data class PlaylistCover(
    val playlistId: Long,
    val source: PlaylistCoverSource,
    val trackId: Long?,
    val image: String?,
    val shuffle: Int = 0,
    val trackIds: List<Long> = emptyList(),
)

/** A playlist the device does not have, with the backup's copy of its cover image to give it, if any. */
data class NewPlaylist(
    val playlist: PlaylistEntity,
    val coverImage: String?,
)

/**
 * The rows a backup adds to the device's library - every one of them written as "keep what is there", so
 * merging the same backup twice adds nothing the second time.
 *
 * @property playlistIds every backed-up playlist's id, to the id it has on this device.
 * @property playlistsModifiedAt the device's playlists the backup also has, to the backup's last change of each.
 */
data class LibraryMergePlan(
    val newPlaylists: List<NewPlaylist>,
    val playlistTracks: List<PlaylistTrackEntity>,
    val playlistsModifiedAt: Map<Long, Long>,
    val favoriteCollections: List<FavoriteCollectionEntity>,
    val arrangements: List<ArrangementEntity>,
    val playStats: List<PlayStatsEntity>,
    val resumePositions: List<ResumePositionEntity>,
    val playlistIds: Map<Long, Long>,
    val videoSubtitles: List<NewVideoSubtitle> = emptyList(),
    val replayHeatmaps: List<ReplayHeatmapEntity> = emptyList(),
    val playlistCovers: List<PlaylistCover> = emptyList(),
    val watchedVideos: List<WatchedVideoEntity> = emptyList(),
    val videoBookmarks: List<VideoBookmarkEntity> = emptyList(),
    val listens: List<ListenEntity> = emptyList(),
    val lyricsOffsets: List<LyricsOffsetEntity> = emptyList(),
    val tasteSignals: List<TasteSignalEntity> = emptyList(),
    val artistPictures: List<BackedUpArtistPicture> = emptyList(),
)

/**
 * Merges [backup] into [local], deciding nothing by order of arrival - so it comes out the same however many
 * times it runs:
 * - a playlist is the device's one of the same name, or a new one, kept at its backed-up id where that is free;
 *   its tracks are added to whichever, each keeping the date it was added first; the device's keeps its cover, unless
 *   that is still the default, when it takes the backup's;
 * - a favorite is added where it is not one already;
 * - a list's hand-made order is the device's where it has one, else the backup's - the playlists' own too, a new
 *   playlist keeping its place among them only where the device's were never arranged; a new one keeps its pin;
 * - a play count is the higher of the two, and a last play the later - adding counts up would count the same
 *   listens twice when a backup comes back to the device it was made on;
 * - a listen, or something done to a track that says how it is liked, is added where the device has none of it from that track
 *   at that moment;
 * - a resume position, a track's lyrics offset, what was settled on for a video's subtitles, or how often each moment of it was watched, is the
 *   device's where it has one, else the backup's;
 * - an artist's picture is the device's where it has one, else the backup's - but one the user chose wins over one found;
 * - a video watched on either is watched, and a place marked in a video on either is marked.
 *
 * Tracks are named in a backup by path; [trackIdOf] gives the id of the library track each now is, or null for
 * one this device does not have, which is left out.
 */
fun planLibraryMerge(backup: BackupLibrary, local: LocalLibrary, trackIdOf: (String) -> Long?): LibraryMergePlan {
    val localByName = local.playlists.associateBy { it.name }
    val takenIds = local.playlists.mapTo(HashSet()) { it.id }
    var nextFreeId = (takenIds + backup.playlists.map { it.id }).maxOrNull()?.plus(1) ?: 1L
    val arePlaylistsArranged = local.playlists.any { it.position != null }

    val playlistIds = HashMap<Long, Long>()
    val newPlaylists = mutableListOf<NewPlaylist>()
    val playlistsModifiedAt = HashMap<Long, Long>()
    val playlistCovers = mutableListOf<PlaylistCover>()
    for (playlist in backup.playlists) {
        val existing = localByName[playlist.name]
        if (existing != null) {
            playlistIds[playlist.id] = existing.id
            playlistsModifiedAt[existing.id] = playlist.modifiedAt
            if (existing.hasDefaultCover()) coverOf(playlist, existing.id, trackIdOf)?.let(playlistCovers::add)
            continue
        }
        val id = if (takenIds.add(playlist.id)) playlist.id else nextFreeId++
        playlistIds[playlist.id] = id
        val hasImage = playlist.coverSource == PlaylistCoverSource.IMAGE && playlist.coverImage != null
        newPlaylists += NewPlaylist(
            playlist = PlaylistEntity(
                id = id,
                name = playlist.name,
                isBuiltIn = playlist.isBuiltIn,
                createdAt = playlist.createdAt,
                modifiedAt = playlist.modifiedAt,
                // Only with its image: one the backup could not carry falls back to the playlist's own tracks.
                coverSource = if (playlist.coverSource == PlaylistCoverSource.IMAGE && !hasImage) PlaylistCoverSource.STACKED else playlist.coverSource,
                coverTrackId = playlist.coverTrackPath?.let(trackIdOf),
                isPinned = playlist.isPinned,
                position = playlist.position.takeUnless { arePlaylistsArranged },
                isGrouped = playlist.isGrouped,
                downloadKey = playlist.downloadKey,
                isChannel = playlist.isChannel,
                folder = playlist.folder,
                coverShuffle = playlist.coverShuffle,
                coverTrackIds = playlist.coverTrackPaths.mapNotNull(trackIdOf),
            ),
            coverImage = playlist.coverImage.takeIf { hasImage },
        )
    }

    val playlistTracks = backup.playlists.flatMap { playlist ->
        playlist.tracks.mapNotNull { track ->
            trackIdOf(track.path)?.let { PlaylistTrackEntity(playlistIds.getValue(playlist.id), it, track.addedAt) }
        }
    }

    val arrangements = backup.arrangements
        .groupBy { it.list to it.instanceId.renamedInstance(it.list, playlistIds) }
        .filterKeys { it !in local.arrangedLists }
        .flatMap { (list, rows) ->
            rows.mapNotNull { row -> trackIdOf(row.path)?.let { ArrangementEntity(list.first, list.second, it, row.position) } }
                .distinctBy { it.trackId }
        }

    val playStats = backup.playStats.mapNotNull { stats ->
        val trackId = trackIdOf(stats.path) ?: return@mapNotNull null
        val existing = local.playStats[trackId]
        PlayStatsEntity(
            trackId = trackId,
            playCount = maxOf(stats.playCount, existing?.playCount ?: 0),
            lastPlayedAt = maxOf(stats.lastPlayedAt, existing?.lastPlayedAt ?: 0L),
        )
    }.distinctBy { it.trackId }

    val resumePositions = backup.resumePositions.mapNotNull { position ->
        trackIdOf(position.path)?.takeIf { it !in local.resumePositionTrackIds }?.let { ResumePositionEntity(it, position.positionMs) }
    }.distinctBy { it.trackId }

    return LibraryMergePlan(
        newPlaylists = newPlaylists,
        playlistTracks = playlistTracks,
        playlistsModifiedAt = playlistsModifiedAt,
        favoriteCollections = backup.favoriteCollections.map {
            FavoriteCollectionEntity(withRenamedPlaylist(it.collection, playlistIds), it.favoritedAt)
        },
        arrangements = arrangements,
        playStats = playStats,
        resumePositions = resumePositions,
        playlistIds = playlistIds,
        videoSubtitles = backup.videoSubtitles.mapNotNull { subtitle ->
            trackIdOf(subtitle.path)?.takeIf { it !in local.videoSubtitleTrackIds }?.let { trackId ->
                NewVideoSubtitle(
                    subtitle = VideoSubtitleEntity(trackId, subtitle.attachedName, subtitle.offsetMs, subtitle.choice),
                    attachedFile = subtitle.attachedFile,
                    translations = subtitle.translations,
                )
            }
        }.distinctBy { it.subtitle.trackId },
        replayHeatmaps = backup.replayHeatmaps.mapNotNull { heatmap ->
            trackIdOf(heatmap.path)?.takeIf { it !in local.replayHeatmapTrackIds }
                ?.let { ReplayHeatmapEntity(it, heatmap.durationMs, Base64.getDecoder().decode(heatmap.playedMs)) }
        }.distinctBy { it.trackId },
        playlistCovers = playlistCovers,
        watchedVideos = backup.watchedVideos.mapNotNull { watched ->
            trackIdOf(watched.path)?.let { WatchedVideoEntity(it, watched.watchedAt) }
        }.distinctBy { it.trackId },
        videoBookmarks = backup.videoBookmarks.mapNotNull { bookmark ->
            trackIdOf(bookmark.path)?.let { VideoBookmarkEntity(it, bookmark.positionMs) }
        }.distinct(),
        // The device's own is kept as the rows are written.
        lyricsOffsets = backup.lyricsOffsets.mapNotNull { offset ->
            trackIdOf(offset.path)?.let { LyricsOffsetEntity(it, offset.offsetMs) }
        }.distinctBy { it.trackId },
        listens = backup.listens.mapNotNull { listen ->
            trackIdOf(listen.path)?.let {
                ListenEntity(it, listen.startedAt, listen.utcOffsetSeconds, listen.listenedMs, listen.isPlay, listen.isVideo, listen.heardShare, listen.isChosen, listen.isSkipped)
            }
        },
        tasteSignals = backup.tasteSignals.mapNotNull { signal ->
            trackIdOf(signal.path)?.let { TasteSignalEntity(it, signal.at, signal.kind, signal.strength) }
        },
        artistPictures = backup.artistPictures.filter { picture ->
            when (local.artistPictures[picture.artistId]) {
                null -> true
                true -> false
                false -> picture.sourceUrl == null
            }
        },
    )
}

/** A playlist's hand-made order is kept under its id; any other list's under what it is named by. */
private fun String.renamedInstance(list: SortableList, playlistIds: Map<Long, Long>): String =
    if (list == SortableList.PLAYLIST_TRACKS) toLongOrNull()?.let(playlistIds::get)?.toString() ?: this else this

/** Whether [this] still has the cover every playlist starts with: its covers stacked, never shuffled, none picked, no image. */
private fun PlaylistEntity.hasDefaultCover(): Boolean =
    coverSource == PlaylistCoverSource.STACKED && coverShuffle == 0 && coverTrackIds.isEmpty() && coverTrackId == null && coverImageUri == null

/**
 * The cover [playlist] had, to give the device's [playlistId] - null where that is the default too, or one this device
 * cannot show: a track it does not have, an image the backup did not carry.
 */
private fun coverOf(playlist: BackedUpPlaylist, playlistId: Long, trackIdOf: (String) -> Long?): PlaylistCover? {
    val trackId = playlist.coverTrackPath?.let(trackIdOf)
    return when (playlist.coverSource) {
        PlaylistCoverSource.STACKED, PlaylistCoverSource.SCATTERED, PlaylistCoverSource.FRAMED, PlaylistCoverSource.GRID, PlaylistCoverSource.SLANTED ->
            PlaylistCover(playlistId, playlist.coverSource, null, null, playlist.coverShuffle, playlist.coverTrackPaths.mapNotNull(trackIdOf))
                .takeUnless { it.source == PlaylistCoverSource.STACKED && it.shuffle == 0 && it.trackIds.isEmpty() }
        PlaylistCoverSource.IMAGE -> playlist.coverImage?.let { PlaylistCover(playlistId, PlaylistCoverSource.IMAGE, null, it) }
        PlaylistCoverSource.TRACK -> trackId?.let { PlaylistCover(playlistId, PlaylistCoverSource.TRACK, it, null) }
        PlaylistCoverSource.FIRST_TRACK, PlaylistCoverSource.LAST_TRACK -> PlaylistCover(playlistId, playlist.coverSource, trackId, null)
    }
}
