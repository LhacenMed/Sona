package com.lhacenmed.sona.feature.backup

import com.lhacenmed.sona.core.database.entity.DownloadCommandEntity
import com.lhacenmed.sona.core.database.entity.DownloadCommandShortcutEntity
import com.lhacenmed.sona.core.database.entity.DownloadEntity
import com.lhacenmed.sona.core.database.entity.DownloadWatchEntity
import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.model.sort.SortableList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The format backups are written in. A backup in a later one is refused rather than half read. */
const val BACKUP_FORMAT_VERSION = 1

/** What a backup says of itself - and of the [device] it was made on, which a backup from before it was kept does not. */
@Serializable
data class BackupManifest(
    val formatVersion: Int,
    val createdAt: Long,
    val appVersionCode: Long,
    val device: BackupDevice? = null,
)

/** The device a backup was made on: the [name] its owner gave it, and its [model] - "Pixel 8". */
@Serializable
data class BackupDevice(val name: String, val model: String) {

    /** What it is called, as shown: the name its owner gave it, or its model where it has none. */
    val label: String get() = name.ifBlank { model }
}

/**
 * Everything the user made in the library, with each track named by its file's path rather than by an id - so
 * it means the same on any device - and the library's files listed by fingerprint, for a restore to compare
 * this device against. The files themselves are not in a backup, only the lyrics and subtitle files beside them.
 */
@Serializable
data class BackupLibrary(
    val playlists: List<BackedUpPlaylist>,
    val favoriteCollections: List<BackedUpFavoriteCollection>,
    val arrangements: List<BackedUpArrangement>,
    val playStats: List<BackedUpPlayStats>,
    val resumePositions: List<BackedUpResumePosition>,
    val media: List<BackedUpMedia>,
    val videoSubtitles: List<BackedUpVideoSubtitle> = emptyList(),
    val replayHeatmaps: List<BackedUpReplayHeatmap> = emptyList(),
    val downloads: BackedUpDownloads = BackedUpDownloads(),
    val watchedVideos: List<BackedUpWatchedVideo> = emptyList(),
    val videoBookmarks: List<BackedUpVideoBookmark> = emptyList(),
    val listens: List<BackedUpListen> = emptyList(),
    val lyricsOffsets: List<BackedUpLyricsOffset> = emptyList(),
    val tasteSignals: List<BackedUpTasteSignal> = emptyList(),
    val sideFiles: List<BackedUpSideFile> = emptyList(),
    val artistPictures: List<BackedUpArtistPicture> = emptyList(),
)

/**
 * A playlist, with [coverImage] the backup's own copy of its cover image, when it has one - and whether it was pinned, and
 * its place in the order the playlists were dragged into: none in a backup made before either was kept.
 */
@Serializable
data class BackedUpPlaylist(
    val id: Long,
    val name: String,
    val isBuiltIn: Boolean,
    val createdAt: Long,
    val modifiedAt: Long,
    val coverSource: PlaylistCoverSource,
    val coverTrackPath: String?,
    val coverImage: String?,
    val tracks: List<BackedUpPlaylistTrack>,
    val isPinned: Boolean = false,
    val position: Int? = null,
    val isGrouped: Boolean = false,
    val downloadKey: String? = null,
    val isChannel: Boolean = false,
    val folder: String? = null,
    val coverShuffle: Int = 0,
    val coverTrackPaths: List<String> = emptyList(),
)

@Serializable
data class BackedUpPlaylistTrack(
    val path: String,
    val addedAt: Long,
)

@Serializable
data class BackedUpFavoriteCollection(
    val collection: String,
    val favoritedAt: Long,
)

@Serializable
data class BackedUpArrangement(
    val list: SortableList,
    val instanceId: String,
    val path: String,
    val position: Int,
)

@Serializable
data class BackedUpPlayStats(
    val path: String,
    val playCount: Int,
    val lastPlayedAt: Long,
)

/** One time a track was played. */
@Serializable
data class BackedUpListen(
    val path: String,
    val startedAt: Long,
    val utcOffsetSeconds: Int,
    val listenedMs: Long,
    val isPlay: Boolean,
    val isVideo: Boolean,
    val heardShare: Float = 0f,
    val isChosen: Boolean = false,
    val isSkipped: Boolean = false,
)

/** Something done to a track that says how the user feels about it - see `TasteSignalEntity`. */
@Serializable
data class BackedUpTasteSignal(
    val path: String,
    val at: Long,
    val kind: String,
    val strength: Float,
)

@Serializable
data class BackedUpResumePosition(
    val path: String,
    val positionMs: Long,
)

@Serializable
data class BackedUpWatchedVideo(
    val path: String,
    val watchedAt: Long,
)

/** How far a track's lyrics were shifted against its sound. */
@Serializable
data class BackedUpLyricsOffset(
    val path: String,
    val offsetMs: Int,
)

/** A place marked in a video. */
@Serializable
data class BackedUpVideoBookmark(
    val path: String,
    val positionMs: Long,
)

/**
 * What was settled on for a video's subtitles, with [attachedFile] the backup's own copy of the file attached to it, and
 * [translations] those of its subtitles Sona translated: the backup's copy of each, by its language.
 */
@Serializable
data class BackedUpVideoSubtitle(
    val path: String,
    val attachedName: String?,
    val attachedFile: String?,
    val offsetMs: Long,
    val choice: String?,
    val translations: Map<String, String> = emptyMap(),
)

/** How often each moment of a video was watched - see `ReplayHeatmap` - its bytes [playedMs] in Base64. */
@Serializable
data class BackedUpReplayHeatmap(
    val path: String,
    val durationMs: Long,
    val playedMs: String,
)

/**
 * The downloader's own, as its rows are kept: what was downloaded - the history - and the commands, their shortcuts and the
 * channels watched the user made. A download's files are not in a backup, only what it says of them.
 */
@Serializable
data class BackedUpDownloads(
    val history: List<DownloadEntity> = emptyList(),
    val commands: List<DownloadCommandEntity> = emptyList(),
    val shortcuts: List<DownloadCommandShortcutEntity> = emptyList(),
    val watches: List<DownloadWatchEntity> = emptyList(),
)

/**
 * A library file as it was backed up: what its bytes were - [fingerprint] - and where it lay. Every library file is
 * listed, so a restore finds each one a playlist or the history names; [isKeptInDrive] says whether its folder was
 * one the user backs up to Drive, which only those are. [addedAtSeconds] is when the library counted it added - 0 in
 * a backup made before it was kept - so files brought back keep the order they were added in.
 */
@Serializable
data class BackedUpMedia(
    val fingerprint: String,
    val path: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val isVideo: Boolean,
    val isKeptInDrive: Boolean = true,
    val durationMs: Long = 0L,
    val addedAtSeconds: Long = 0L,
)

/**
 * A lyrics or subtitle file that lay at [path], beside the track at [trackPath], with [file] the backup's own copy of it -
 * one copy where two tracks share it.
 */
@Serializable
data class BackedUpSideFile(
    val trackPath: String,
    val path: String,
    val file: String,
)

/**
 * The picture an artist is shown by. One found on the web is named by where it was, [sourceUrl], to be read from there again:
 * hundreds of them would weigh on every backup. One the user chose has none, and the backup carries its image.
 */
@Serializable
data class BackedUpArtistPicture(
    val artistId: Long,
    val sourceUrl: String?,
)

/** One stored setting's value, of each kind a settings file holds. */
@Serializable
sealed interface BackedUpSetting {
    val value: Any

    @Serializable
    @SerialName("boolean")
    data class BooleanSetting(override val value: Boolean) : BackedUpSetting

    @Serializable
    @SerialName("int")
    data class IntSetting(override val value: Int) : BackedUpSetting

    @Serializable
    @SerialName("long")
    data class LongSetting(override val value: Long) : BackedUpSetting

    @Serializable
    @SerialName("float")
    data class FloatSetting(override val value: Float) : BackedUpSetting

    @Serializable
    @SerialName("string")
    data class StringSetting(override val value: String) : BackedUpSetting

    @Serializable
    @SerialName("stringSet")
    data class StringSetSetting(override val value: Set<String>) : BackedUpSetting
}

@Suppress("UNCHECKED_CAST")
internal fun backedUpSettingOf(value: Any): BackedUpSetting = when (value) {
    is Boolean -> BackedUpSetting.BooleanSetting(value)
    is Int -> BackedUpSetting.IntSetting(value)
    is Long -> BackedUpSetting.LongSetting(value)
    is Float -> BackedUpSetting.FloatSetting(value)
    is String -> BackedUpSetting.StringSetting(value)
    is Set<*> -> BackedUpSetting.StringSetSetting(value as Set<String>)
    else -> error("A setting of type ${value::class.simpleName} cannot be backed up")
}
