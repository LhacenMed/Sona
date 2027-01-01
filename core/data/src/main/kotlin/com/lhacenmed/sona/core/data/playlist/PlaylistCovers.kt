package com.lhacenmed.sona.core.data.playlist

import com.lhacenmed.sona.core.database.dao.PlaylistWithCount
import com.lhacenmed.sona.core.common.cover.pickedCoverArtUris
import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.model.CollageLayout
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.collageSeed

/**
 * What the playlist [playlistId] draws, its cover being this: for a collage, the covers the user picked - by their tracks, among
 * [trackCoverArtUris] - then a few of [coverArtUris], every distinct cover it holds, at random and the same until shuffled, see
 * [pickedCoverArtUris]; else the one image it names, or its first track's that has
 * one - see [topCoverArtUris] - wherever the choice has nothing to show: a track without artwork, or a chosen track no longer in the
 * library.
 *
 * The one rule for the playlist everywhere it is drawn and for the editor's preview of it, so what the
 * editor shows is what saving it gives. [sortedTracks] - the playlist's tracks in its current sort - is
 * read only for the first and last track, and [chosenTrackCoverArtUri] only for a chosen track.
 */
fun PlaylistCover.coverArtUris(
    playlistId: Long,
    coverArtUris: Collection<String>,
    sortedTracks: List<Track>,
    chosenTrackCoverArtUri: String?,
    trackCoverArtUris: Map<Long, String>,
): List<String> {
    val chosenCoverArtUri = when (this) {
        is PlaylistCover.Collage -> return (trackIds.mapNotNull(trackCoverArtUris::get) + pickedCoverArtUris(coverArtUris, collageSeed(playlistId))).distinct()
        PlaylistCover.FirstTrack -> sortedTracks.firstOrNull()?.coverArtUri
        PlaylistCover.LastTrack -> sortedTracks.lastOrNull()?.coverArtUri
        is PlaylistCover.OfTrack -> chosenTrackCoverArtUri
        is PlaylistCover.Image -> uri
    }
    return chosenCoverArtUri?.let(::listOf) ?: sortedTracks.topCoverArtUris().ifEmpty { coverArtUris.take(1) }
}

/** What a list of these tracks, in its order, is drawn with: the cover of its first that has one - none where none has. */
fun List<Track>.topCoverArtUris(): List<String> = listOfNotNull(firstNotNullOfOrNull { it.coverArtUri?.takeIf(String::isNotEmpty) })

/** The cover a stored row names. A source missing the value it needs reads as the default. */
internal fun PlaylistWithCount.cover(): PlaylistCover = when (coverSource) {
    PlaylistCoverSource.FIRST_TRACK -> PlaylistCover.FirstTrack
    PlaylistCoverSource.LAST_TRACK -> PlaylistCover.LastTrack
    PlaylistCoverSource.TRACK -> coverTrackId?.let(PlaylistCover::OfTrack) ?: PlaylistCover.Default
    PlaylistCoverSource.IMAGE -> coverImageUri?.let(PlaylistCover::Image) ?: PlaylistCover.Default
    // Each collage is stored by its layout's name.
    else -> PlaylistCover.Collage(CollageLayout.valueOf(coverSource.name), coverShuffle, coverTrackIds)
}

/** The covers of the tracks its collage is picked from, by their tracks. */
internal fun PlaylistWithCount.trackCoverArtUris(): Map<Long, String> =
    coverTrackArtUris?.lines()?.associate { it.substringBefore(' ').toLong() to it.substringAfter(' ') }.orEmpty()

internal val PlaylistCover.source: PlaylistCoverSource
    get() = when (this) {
        is PlaylistCover.Collage -> PlaylistCoverSource.valueOf(layout.name)
        PlaylistCover.FirstTrack -> PlaylistCoverSource.FIRST_TRACK
        PlaylistCover.LastTrack -> PlaylistCoverSource.LAST_TRACK
        is PlaylistCover.OfTrack -> PlaylistCoverSource.TRACK
        is PlaylistCover.Image -> PlaylistCoverSource.IMAGE
    }

/** The cover a playlist is made with: a collage in a layout of its own, kept as if it had been picked - so nothing changes it later. */
internal fun newPlaylistCover(): PlaylistCoverSource = PlaylistCoverSource.valueOf(CollageLayout.entries.random().name)
