package com.lhacenmed.sona.core.model

/** What a playlist's cover shows - chosen in its editor. */
sealed interface PlaylistCover {

    /**
     * A few of its tracks' covers as one, laid out as [layout]: those of [trackIds] first, in that order, where the user picked them,
     * and any place left over filled at random - with which ones, and how, the playlist's own until shuffled: see [shuffle].
     */
    data class Collage(val layout: CollageLayout, val shuffle: Int = 0, val trackIds: List<Long> = emptyList()) : PlaylistCover

    /** The cover of whichever track the playlist's current sort puts first - it follows every re-sort and reorder. */
    data object FirstTrack : PlaylistCover

    /** The cover of whichever track the playlist's current sort puts last. */
    data object LastTrack : PlaylistCover

    /** The cover of one track, in this playlist or anywhere in the library. */
    data class OfTrack(val trackId: Long) : PlaylistCover

    /** An image from the device, held as the app's own copy once saved. */
    data class Image(val uri: String) : PlaylistCover

    companion object {
        /** What a playlist has until another is chosen: a pile of its own covers, which is seen to be many things rather than one. */
        val Default: PlaylistCover = Collage(CollageLayout.STACKED)
    }
}

/** How this lays several covers out - a neat pile for one that shows a single cover, which stands alone in any. */
val PlaylistCover.collageLayout: CollageLayout get() = (this as? PlaylistCover.Collage)?.layout ?: CollageLayout.STACKED

/** What keeps this cover of the playlist [playlistId] laid out the same every time it is drawn, until it is shuffled. */
fun PlaylistCover.collageSeed(playlistId: Long): Int = playlistId.hashCode() + ((this as? PlaylistCover.Collage)?.shuffle ?: 0)
