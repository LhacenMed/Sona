package com.lhacenmed.sona.core.model

/** What tells a file is someone's recording rather than music. */
enum class RecordingReason {
    VOICE_MESSAGE,
    VOICE_MEMO,
    CALL,

    /** Sent on a messenger with nothing to say what it is, and kept in the quality only voices are. */
    VOICE_QUALITY,
}

/** A recording left out of the library - see `LibrarySettings.hidesRecordings`. [mediaStoreId] is 0 for a file Android has not indexed. */
data class HiddenRecording(
    val path: String,
    val mediaStoreId: Long,
    val title: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val reason: RecordingReason,
)

/** [this] as a track, to be listened to: the library has none of it. */
fun HiddenRecording.toTrack() = Track(
    id = path.hashCode().toLong(),
    mediaStoreId = mediaStoreId,
    title = title,
    artist = UnknownNames.ARTIST,
    artistId = 0L,
    album = UnknownNames.ALBUM,
    albumId = 0L,
    genre = null,
    genreId = null,
    path = path,
    folderPath = path.substringBeforeLast('/'),
    durationMs = durationMs,
    trackNumber = null,
    discNumber = null,
    year = null,
    dateAddedSeconds = 0L,
    coverArtUri = null,
    isManuallyScanned = mediaStoreId == 0L,
    isVideo = false,
    sizeBytes = sizeBytes,
)
