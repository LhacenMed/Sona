package com.lhacenmed.sona.core.model

/**
 * A user-ordered list of tracks - music, videos, or both.
 *
 * [isBuiltIn] is Favorites: it appears first and cannot be renamed or deleted, but is otherwise an
 * ordinary playlist - it takes folders, exports to M3U, reorders by dragging and takes a cover like any other.
 */
data class Playlist(
    val id: Long,
    val name: String,
    val isBuiltIn: Boolean,
    /** Every track it holds, its videos among them. */
    val trackCount: Int,
    /** How many of [trackCount] are videos. */
    val videoCount: Int,
    /** What the cover was chosen to show. */
    val cover: PlaylistCover,
    /**
     * What its cover is drawn from: the one image [cover] names, or - a collage - every distinct cover among the
     * playlist's tracks, in the order it takes them.
     */
    val coverArtUris: List<String>,
    /** Held above the other playlists, whatever they are sorted by. */
    val isPinned: Boolean = false,
    /** Listed as one in the library's Songs and Videos, in place of each of its songs and videos - see [LibraryRow]. */
    val isGrouped: Boolean = false,
    /** Whether it was made of what was downloaded, rather than by the user - and, then, whether of a channel's own videos. */
    val isDownloaded: Boolean = false,
    val isChannel: Boolean = false,
    /** The folder the user put it in, by its name. */
    val folder: String? = null,
    /** How much of it is saved, while it is still being downloaded. */
    val downloading: PlaylistDownload? = null,
) {
    /** How [coverArtUris] are laid out as one, and what keeps that the same every time it is drawn. */
    val coverLayout: CollageLayout get() = cover.collageLayout
    val coverSeed: Int get() = cover.collageSeed(id)
}

/** A playlist being downloaded: [savedCount] of its [totalCount] items are saved. */
data class PlaylistDownload(val savedCount: Int, val totalCount: Int)
