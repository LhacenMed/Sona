package com.lhacenmed.sona.core.data.duplicates

import com.lhacenmed.sona.core.model.CopyGroup
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import kotlin.math.ln
import kotlin.math.roundToInt

/** How much two files of one recording may differ in length: what one has before it starts, or after it ends. */
internal const val MAX_LENGTH_DIFFERENCE_MS = 12_000L

/** The same for a video, whose picture is looked at in the same places. */
internal const val MAX_VIDEO_LENGTH_DIFFERENCE_MS = 2_000L

/** Formats that keep a song as it was, which no number of kilobits beats. */
private val LosslessFormats = setOf("flac", "wav", "aiff", "aif", "ape", "wv")

/** Formats that sound as good as MP3 in fewer kilobits. */
private val NewerFormats = setOf("m4a", "aac", "opus", "ogg", "webm")

/** What makes a song another version, though most of it may sound the same. */
private val VersionWords =
    Regex("""\b(instrumental|karaoke|a ?cappella|remix|live|slowed|reverb|sped up|nightcore|8d|acoustic|cover|extended|radio edit|demo|unplugged)\b""", RegexOption.IGNORE_CASE)

/** What is known of how a track is used, for the copy worth keeping to be told. */
internal class CopyUse(private val listedIds: Set<Long>, private val playCounts: Map<Long, Int>) {
    fun isListed(track: Track): Boolean = track.id in listedIds
    fun playsOf(track: Track): Int = playCounts[track.id] ?: 0
}

/**
 * Whether [a] and [b] may be one going by what they say of themselves, [wordsOfA] and [wordsOfB] the versions they say they are of
 * their song: two that say otherwise are two songs - but one saying nothing, sent or saved without a name, is left to its sound.
 */
internal fun mayBeOneVersion(a: Track, wordsOfA: Set<String>, b: Track, wordsOfB: Set<String>): Boolean =
    wordsOfA == wordsOfB || wordsOfA.isEmpty() && a.artist == UnknownNames.ARTIST || wordsOfB.isEmpty() && b.artist == UnknownNames.ARTIST

/** The version [this] says it is of its song, if any. */
internal fun Track.versionWords(): Set<String> =
    VersionWords.findAll("$title ${path.substringAfterLast('/')}").mapTo(HashSet()) { it.value.lowercase().replace(" ", "") }

/** How good [this] sounds, in steps a listener could tell apart. */
private fun Track.qualityStep(): Int {
    val extension = path.substringAfterLast('.', "").lowercase()
    if (extension in LosslessFormats) return Int.MAX_VALUE
    val kilobits = if (durationMs > 0) sizeBytes * 8.0 / durationMs else 0.0
    val asMp3 = if (extension in NewerFormats) kilobits * 1.5 else kilobits
    return if (asMp3 < 1) 0 else (ln(asMp3) / ln(1.35)).roundToInt()
}

/** [this], the copy worth keeping first: the best to hear or see, then the one that says what it is, is used, and lies with the music. */
internal fun List<Track>.bestFirst(use: CopyUse): List<Track> = sortedWith(
    compareByDescending<Track> { it.width.toLong() * it.height }
        .thenByDescending { it.qualityStep() }
        .thenByDescending { it.artist != UnknownNames.ARTIST }
        .thenByDescending { use.isListed(it) }
        .thenByDescending { use.playsOf(it) }
        .thenBy { "/Android/" in it.path }
        .thenBy { it.dateAddedSeconds }
        .thenBy { it.id },
)

/** Tracks found alike, [percent] sure. */
internal class Likeness(val first: Long, val second: Long, val percent: Int)

/** [tracks] in groups of those [likenesses] join, directly or through another, as sure as the least sure of what holds each together. */
internal fun groupsOf(tracks: List<Track>, likenesses: List<Likeness>, use: CopyUse): List<CopyGroup> {
    val leaders = HashMap<Long, Long>()
    fun leaderOf(id: Long): Long = generateSequence(id) { leaders[it] }.last()
    val percents = HashMap<Long, Int>()
    // The surest first, so what joins a group last is what it is least sure of.
    likenesses.sortedByDescending { it.percent }.forEach { likeness ->
        val first = leaderOf(likeness.first)
        val second = leaderOf(likeness.second)
        if (first == second) return@forEach
        leaders[second] = first
        percents[first] = minOf(likeness.percent, percents[first] ?: 100, percents[second] ?: 100)
    }
    return tracks.groupBy { leaderOf(it.id) }
        .filterValues { it.size > 1 }
        .map { (leader, members) -> CopyGroup(members.bestFirst(use), percents.getValue(leader)) }
}
