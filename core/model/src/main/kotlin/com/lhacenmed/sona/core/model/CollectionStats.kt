package com.lhacenmed.sona.core.model

/**
 * What a collection's tracks add up to - what it can be sorted by beyond its name and counts: how long they
 * play, how much they are liked together, as Your top ranks them, and when the first of them joined the library.
 */
data class CollectionStats(
    val durationMs: Long = 0L,
    val liking: Double = 0.0,
    val dateAddedSeconds: Long = 0L,
)
