package com.lhacenmed.sona.core.model

/** What the song repeated a count of times does once it has played its last time. */
enum class RepeatCountEnd {
    /** Pauses at its end: the queue waits there, and goes on as the repeat mode says once played again. */
    PAUSE,

    /** Plays on as the repeat mode says, as though the count had never been. */
    PLAY_ON,
}

/**
 * The song playing, played [left] times - this time among them - then ended as [end] says: whichever the end, it counts down
 * the same, to its last time, 1.
 */
data class RepeatCount(val left: Int, val end: RepeatCountEnd) {

    /** The count once the song has come round again: one fewer - or none, this having been its last time. */
    fun next(): RepeatCount? = if (left > 1) copy(left = left - 1) else null

    /** Whether the song comes round again after this time. */
    val repeats: Boolean get() = left > 1

    /** Whether this is its last time, paused at its end. */
    val pausesAtEnd: Boolean get() = left == 1 && end == RepeatCountEnd.PAUSE

    companion object {
        /** The most times a song can be set to repeat. */
        const val MAX_TIMES = 999
    }
}
