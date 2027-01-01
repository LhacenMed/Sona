package com.lhacenmed.sona.core.model

/**
 * One row of the library's Songs or Videos: a song or a video alone, or a playlist its own are grouped in - see
 * [Playlist.isGrouped] - so a long one downloaded whole stands among the rest as one.
 */
sealed interface LibraryRow {
    /** What the row stands for, in the order it plays. */
    val tracks: List<Track>

    /** What the row is sorted as, among the others. */
    val sortedAs: Track

    data class Single(val track: Track) : LibraryRow {
        override val tracks: List<Track> get() = listOf(track)
        override val sortedAs: Track get() = track
    }

    /** [playlist], as [tracks] of it: its songs in Songs, its videos in Videos. */
    data class Group(val playlist: Playlist, override val tracks: List<Track>) : LibraryRow {
        /** By its own name, as long as all it holds, and as new as the newest of it. */
        override val sortedAs: Track = tracks.maxBy { it.dateAddedSeconds }.copy(title = playlist.name, durationMs = tracks.sumOf { it.durationMs })
    }
}
