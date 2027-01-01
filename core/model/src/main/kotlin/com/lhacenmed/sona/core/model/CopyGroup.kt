package com.lhacenmed.sona.core.model

/**
 * Tracks that are one song, or one video, kept more than once: the best to keep first. [matchPercent] is how sure that is - 100 only
 * for [isExact], the same file byte for byte.
 */
data class CopyGroup(val tracks: List<Track>, val matchPercent: Int) {
    val isExact: Boolean get() = matchPercent == EXACT_MATCH_PERCENT

    /** What tells this group from others, whichever of its tracks is kept. */
    val key: Long get() = tracks.minOf { it.id }

    companion object {
        const val EXACT_MATCH_PERCENT = 100
    }
}
