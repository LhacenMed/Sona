package com.lhacenmed.sona.core.model

/** The fewest covers a collage takes; with fewer, the first stands alone, as one cover would. */
const val MIN_COLLAGE_COVERS = 4

/** How the covers of many tracks are laid out as one - of [coverCount] of them at most. */
enum class CollageLayout(val coverCount: Int) {
    /** Four covers stacked diagonally, like a neat pile, the first in front: Auxio's playlist cover. */
    STACKED(MIN_COLLAGE_COVERS),

    /** Four covers scattered at a seeded tilt, like a messy pile of records: Auxio's artist cover. */
    SCATTERED(MIN_COLLAGE_COVERS),

    /** Four covers framed edge to edge, as if hung on a wall: Auxio's genre cover. */
    FRAMED(MIN_COLLAGE_COVERS),

    /** Covers of one size in even rows: nine, or four where there are not as many. */
    GRID(9),

    /** Rows of covers running off every edge, the whole wall on a slant. */
    SLANTED(9);

    /** How many covers this shows of [available]. */
    fun coversShown(available: Int): Int = if (this == GRID && available < coverCount) minOf(available, MIN_COLLAGE_COVERS) else minOf(available, coverCount)

    companion object {
        /** The layout of what is never given one - a folder - by its [seed]: its own, and always the same. */
        fun of(seed: Int): CollageLayout = entries[seed.mod(entries.size)]
    }
}
