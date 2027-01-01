package com.lhacenmed.sona.core.common.cover

/** The most covers a collage is given: all the largest layout shows, and a few for any that do not open. */
private const val MAX_COLLAGE_COVERS = 12

/**
 * Covers picked at random among [coverArtUris] for a collage of them - the same ones every time for one [seed], with nothing kept.
 * Each cover has its place by itself, whatever else is there: one added or taken away changes the collage only where it is in it, and
 * a cover edited keeps its place.
 */
fun pickedCoverArtUris(coverArtUris: Iterable<String?>, seed: Int): List<String> = coverArtUris
    .filterNotNullTo(LinkedHashSet())
    .filter { it.isNotEmpty() }
    .map { it to placeOf(it.substringBefore('#'), seed) }
    .sortedWith(compareBy({ it.second }, { it.first }))
    .take(MAX_COLLAGE_COVERS)
    .map { it.first }

/** A number for [coverArtUri] that looks random, [seed] deciding it - SplitMix64's own mixing, so that near seeds share nothing. */
private fun placeOf(coverArtUri: String, seed: Int): Long {
    var mixed = (seed.toLong() shl 32 or (coverArtUri.hashCode().toLong() and 0xFFFFFFFFL)) + -0x61c8864680b583ebL
    mixed = (mixed xor (mixed ushr 30)) * -0x40a7b892e31b1a47L
    mixed = (mixed xor (mixed ushr 27)) * -0x6b2fb644ecceee15L
    return mixed xor (mixed ushr 31)
}

/**
 * Every distinct cover among [coverArtUris], the most shared first, as many as a collage is given: Auxio's `CoverCollection.from`.
 *
 * This is the order a composed cover draws in, so it has to come out the same every time it is
 * computed - covers shared equally therefore keep Auxio's tiebreak, the later address first, rather
 * than whatever order the rows arrived in.
 */
fun rankedCoverArtUris(coverArtUris: Iterable<String?>): List<String> =
    rankedCoverArtUris(
        coverArtUris.filterNotNull().filter { it.isNotEmpty() }.groupingBy { it }.eachCount(),
    )

/** The same ranking, for covers a query has already counted rather than a list to be counted here. */
fun rankedCoverArtUris(coverArtUriCounts: Map<String, Int>): List<String> =
    coverArtUriCounts.entries
        .sortedByDescending { it.key }
        .sortedByDescending { it.value }
        .take(MAX_COLLAGE_COVERS)
        .map { it.key }
