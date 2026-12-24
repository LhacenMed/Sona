package com.lhacenmed.sona.core.model

data class Track(
    val id: Long,
    val mediaStoreId: Long,
    val title: String,
    val artist: String,
    val artistId: Long,
    val album: String,
    val albumId: Long,
    /** Every genre the track is in, joined - see [genres]. */
    val genre: String?,
    /** The first of [genreIds]: the genre [genre] names first. */
    val genreId: Long?,
    val path: String,
    val folderPath: String,
    val durationMs: Long,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    val dateAddedSeconds: Long,
    val coverArtUri: String?,
    val isManuallyScanned: Boolean,
    /** A video file, of which only the sound is played - listed in the Videos tab, never among the music. */
    val isVideo: Boolean,
    /**
     * Every artist the track is credited to, [artistId] - the one [artist] names first - leading: more than
     * one where its credit names several and the library separates them.
     */
    val artistIds: List<Long> = listOf(artistId),
    /** Every genre the track is in, [genreId] leading: more than one where its tag names several - see [genreNamesIn]. */
    val genreIds: List<Long> = listOfNotNull(genreId),
    /** A video's frame, in pixels - 0 for a track, or where it is not known. */
    val width: Int = 0,
    val height: Int = 0,
    /** The file's size - 0 where it is not known. */
    val sizeBytes: Long = 0L,
)

/**
 * Whose a video is: the channel it came from, as its file names it - in the same tag as a song's artist, which is what every
 * downloader writes it to. Null for a song, and for a video of no channel, as one the camera took.
 */
val Track.channel: String? get() = artist.takeIf { isVideo && it.isNotBlank() && it != UnknownNames.ARTIST }

/** The line under the track's title: a song's artist, a video's channel - or, for one of none, the folder it is in. */
val Track.byline: String get() = if (isVideo) channel ?: album else artist
