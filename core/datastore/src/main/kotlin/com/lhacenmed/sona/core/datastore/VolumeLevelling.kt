package com.lhacenmed.sona.core.datastore

/**
 * Which of a song's ReplayGain tags evens out how loud it plays - Auxio's ReplayGain modes. A song with neither tag plays as
 * it is.
 */
enum class VolumeLevelling {
    OFF,

    /** Every song brought to the same loudness. */
    TRACK,

    /** Every album to the same loudness, its songs kept as loud as each other as they were mastered. */
    ALBUM,

    /** An album's levelling while a whole album plays, each song's own otherwise. */
    AUTO,
}
