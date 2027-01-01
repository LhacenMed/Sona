/*
 * The way a file's parts are shared out and split is AB Download Manager's (https://github.com/amir1376/ab-download-manager) -
 * its `RangedPart` and `PartSplitSupport`. Copyright AmirHossein Abdolmotallebi, licensed under the Apache
 * License, Version 2.0: https://www.apache.org/licenses/LICENSE-2.0
 */
package com.lhacenmed.sona.core.downloader.transfer

/**
 * How much of a file one connection takes at a time: little enough that its start is whole soon, and plays while the rest
 * downloads; enough that asking for the next is no part of the time it takes.
 */
internal const val PART_BYTES = 512L * 1024

/** The smallest part a file is split into - smaller is not worth a connection of its own. */
internal const val MIN_PART_BYTES = 128L * 1024

/**
 * The bytes from [from] to [to], both included, of a file fetched in parts at once - [current] the next one to fetch. Its [to]
 * draws closer as another connection takes the rest of it - see [FileParts.next].
 */
internal class FilePart(val from: Long, to: Long, current: Long = from) {
    @Volatile var to: Long = to
        internal set

    @Volatile var current: Long = current
        internal set

    /** The last byte its connection holds as its own, about to read it: where a split may begin no sooner than past. */
    internal var claimedTo: Long = current - 1

    val isComplete: Boolean get() = current > to
}

/**
 * The parts of one file, shared out among the connections fetching it: a connection free takes the first part no one fetches -
 * from where a player waits, where one does, see [heldFrom] - so the file is whole from its start on, and plays as it downloads.
 * Once none is left, it takes half of what is left of the largest one being fetched - AB Download Manager's dynamic parts - so
 * every connection keeps fetching to the end. Safe to call from every connection at once.
 *
 * What is left of [parts] is cut into pieces of [PART_BYTES], however they were left.
 */
internal class FileParts(parts: List<FilePart>) {
    private val all = parts.sortedBy { it.from }.flatMapTo(mutableListOf()) { part ->
        val fetched = FilePart(part.from, part.current - 1, part.current).takeIf { part.current > part.from }
        listOfNotNull(fetched) + (part.current..part.to step PART_BYTES).map { FilePart(it, minOf(part.to, it + PART_BYTES - 1)) }
    }
    private val fetching = mutableSetOf<FilePart>()

    /** Where a player waits for more of the file - see [heldFrom]. */
    private var wantedFrom = 0L

    /**
     * Every part as it stands this moment, in order, none of them mid-split - what is recorded to carry on from. One fetched
     * whole is one with the next, so the first reaches as far as the file is whole from its start.
     */
    fun snapshot(): List<FilePart> = synchronized(this) {
        all.sortedBy { it.from }.fold(mutableListOf()) { joined, part ->
            val before = joined.lastOrNull()?.takeIf { it.isComplete }
            if (before != null) joined.removeAt(joined.lastIndex)
            joined.apply { add(FilePart(before?.from ?: part.from, part.to, part.current)) }
        }
    }

    /**
     * How many bytes the file holds from [position] on without a gap, counted no further than [wanted]. None, and whoever reads
     * it there waits for them: they are fetched next.
     */
    fun heldFrom(position: Long, wanted: Long): Long = synchronized(this) {
        var end = position
        while (end - position < wanted) end = all.firstOrNull { it.from <= end && end < it.current }?.current ?: break
        if (end == position) wantedFrom = position
        minOf(end - position, wanted)
    }

    /** Whether every byte of the file is fetched. */
    val isComplete: Boolean get() = synchronized(this) { all.all { it.isComplete } }

    /** [part] is fetched by no one any longer, unfinished: another connection's to take. */
    fun release(part: FilePart): Unit = synchronized(this) { fetching -= part }

    /** The bytes fetched of the whole file so far. */
    val doneBytes: Long get() = synchronized(this) { all.sumOf { it.current - it.from } }

    /**
     * The part a connection free fetches next - the first no one fetches, from where a player waits on, else one split off the
     * largest being fetched - and [done], the one it fetched, no longer its own. Null once there is none worth a connection.
     */
    fun next(done: FilePart?): FilePart? = synchronized(this) {
        done?.let(fetching::remove)
        val waiting = all.filter { !it.isComplete && it !in fetching }
        (waiting.firstOrNull { it.to >= wantedFrom } ?: waiting.firstOrNull() ?: split())?.also(fetching::add)
    }

    /** How many bytes [part]'s connection may read now, at most [wanted]: those it holds, its hold reaching further if it must. */
    fun claim(part: FilePart, wanted: Long): Long = synchronized(this) {
        if (part.claimedTo - part.current + 1 < wanted) part.claimedTo = minOf(part.to, part.current + wanted - 1)
        (part.claimedTo - part.current + 1).coerceAtLeast(0)
    }

    /** Half of what lies past the hold of the part being fetched that has the most left there, as a part of its own. */
    private fun split(): FilePart? {
        val largest = fetching.maxByOrNull { it.to - it.claimedTo } ?: return null
        val unheld = largest.to - largest.claimedTo
        val half = unheld / 2 + unheld % 2
        if (unheld - half < MIN_PART_BYTES) return null
        val newPart = FilePart(from = largest.claimedTo + half + 1, to = largest.to)
        largest.to = newPart.from - 1
        all += newPart
        return newPart
    }
}
