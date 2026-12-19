package com.lhacenmed.sona.core.model

data class Artist(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    /** What its cover is composed from: its own picture, where one was found, or every distinct cover among its tracks, the most shared first. */
    val coverArtUris: List<String>,
    /** What its tracks add up to, as the library lists it - see [CollectionStats]. */
    val stats: CollectionStats = CollectionStats(),
)
