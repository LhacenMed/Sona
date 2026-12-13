package com.lhacenmed.sona.core.data.taste

import com.lhacenmed.sona.core.database.entity.ListenEntity
import com.lhacenmed.sona.core.database.entity.TasteSignalEntity
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

// Every number taste is tuned by stands here.

private const val DAY_MS = 24L * 60 * 60 * 1000

/** The score of a song nothing is known of, and how many listens' worth of it every song starts with: one skip barely moves it. */
private const val NEUTRAL_SCORE = 0.5
private const val NEUTRAL_LISTENS = 6.0

/** How long it takes a listen to count half as much, and how far back any is looked at. */
private const val HALF_LIFE_MS = 180.0 * DAY_MS
internal const val TASTE_WINDOW_MS = 730L * DAY_MS

private const val CHOSEN_BONUS = 0.5

/** What a favorite starts from instead: where little is known of it the heart speaks, then how it is listened to does. */
private const val FAVORITE_SCORE = 0.75

/** Plays from before dates were kept speak for a song as this many listens right through, at most. */
private const val MAX_UNDATED_LISTENS = 5

/** A skip this early in a song, [SEARCH_RUN_LENGTH] of them back to back, is looking for a song rather than disliking these. */
private const val QUICK_SKIP_SHARE = 0.25f
private const val SEARCH_RUN_LENGTH = 3
private const val SEARCH_GAP_MS = 10_000L
private const val SEARCH_EVIDENCE = 0.1

/** Skipping a song heard this recently is being tired of it, and shuffle holds it back as long. */
private const val REST_MS = DAY_MS
private const val HEARD_SHARE = 0.5f
private const val RESTED_LEAST = 0.1

/** How much likelier than a neutral song the most liked is to come up, and the least liked less likely: reached a whole point away. */
private const val MAX_LIFT = 4.0

/** How far ahead another artist is looked for, so one is not heard twice in a row. */
private const val ARTIST_LOOK_AHEAD = 10

/** How many songs heard through either side of one are heard with it - what it is liked alongside. */
private const val COMPANION_REACH = 3

/** How far what a song's artist, genre and companions are liked moves where it starts: half, as they are not the song itself. */
private const val KIN_TRUST = 0.5

/** Listens further apart than this are in different sittings, never heard together. */
private const val SITTING_GAP_MS = 30L * 60 * 1000

/**
 * How much each song is liked, learned from how it is listened to and what the user does to it - see [TasteSignal]: the average
 * of what each says rather than a total, so playing a song more does not by itself raise it, and old ones fade alike.
 */
class Tastes internal constructor(
    private val points: Map<Long, Double> = emptyMap(),
    private val evidence: Map<Long, Double> = emptyMap(),
    private val lastHeardAt: Map<Long, Long> = emptyMap(),
    /** Where a song starts from when little is known of it: how its artist, its genre and the songs heard with it are liked. */
    private val starts: Map<Long, Double> = emptyMap(),
    /** The songs the user keeps out of shuffle - see [TasteSignal.KEPT_OUT_OF_SHUFFLE]. */
    val keptOut: Set<Long> = emptySet(),
) {
    /** How much [trackId] is liked: 0.5 when nothing is known, up to 1.5 for a song always asked for and heard through. */
    fun likingOf(trackId: Long, isFavorite: Boolean): Double {
        val start = if (isFavorite) FAVORITE_SCORE else starts[trackId] ?: NEUTRAL_SCORE
        return pooled(points[trackId] ?: 0.0, evidence[trackId] ?: 0.0, start)
    }

    /** How much the songs [trackIds] are liked together - an artist's, an album's, a genre's. */
    fun likingOf(trackIds: Collection<Long>): Double =
        pooled(trackIds.sumOf { points[it] ?: 0.0 }, trackIds.sumOf { evidence[it] ?: 0.0 })

    /** How likely [trackId] is to come up next to a neutral song's 1: at most [MAX_LIFT], never none - less while just heard. */
    fun weightOf(trackId: Long, isFavorite: Boolean, now: Long): Double {
        val lift = MAX_LIFT.pow(likingOf(trackId, isFavorite) - NEUTRAL_SCORE)
        val sinceHeard = lastHeardAt[trackId]?.let { now - it } ?: REST_MS
        return lift * (sinceHeard.toDouble() / REST_MS).coerceIn(RESTED_LEAST, 1.0)
    }
}

/** The average of what [points] over [evidence] say, begun from [start] as [NEUTRAL_LISTENS] listens: one listen barely moves it. */
private fun pooled(points: Double, evidence: Double, start: Double = NEUTRAL_SCORE): Double =
    (start * NEUTRAL_LISTENS + points) / (NEUTRAL_LISTENS + evidence)

/**
 * What [listens] - oldest first - [undatedPlays], by track, and [signals], oldest first, say as of [now]. [tracksById] says
 * whose artist and genre each song is, for what is liked of those to speak for a song little heard.
 */
fun tastesOf(
    listens: List<ListenEntity>,
    undatedPlays: Map<Long, Int>,
    now: Long,
    signals: List<TasteSignalEntity> = emptyList(),
    tracksById: Map<Long, Track> = emptyMap(),
): Tastes {
    val points = HashMap<Long, Double>()
    val evidence = HashMap<Long, Double>()
    fun add(trackId: Long, value: Double, weight: Double) {
        points.merge(trackId, value * weight, Double::plus)
        evidence.merge(trackId, weight, Double::plus)
    }
    undatedPlays.forEach { (trackId, plays) -> add(trackId, 1.0, minOf(plays, MAX_UNDATED_LISTENS).toDouble()) }

    val searching = searchesIn(listens)
    val heardAt = HashMap<Long, Long>()
    listens.forEachIndexed { index, listen ->
        val share = listen.heardShare.toDouble()
        // Skipped though it came up by itself: the one thing that can speak against a song.
        val isPassedOver = listen.isSkipped && !listen.isChosen
        val isTired = isPassedOver && heardAt[listen.trackId]?.let { listen.startedAt - it < REST_MS } == true
        val value = (if (isPassedOver && share < 0.5) 2 * share - 0.5 else maxOf(share, NEUTRAL_SCORE)) + if (listen.isChosen) CHOSEN_BONUS else 0.0
        val weight = when {
            isTired -> 0.0
            index in searching -> SEARCH_EVIDENCE
            isPassedOver -> 1.0
            // Stopped, or the app closed: it says as much as was heard.
            else -> share
        }
        add(listen.trackId, value, weight * fadeOf(listen.startedAt, now))
        if (listen.heardShare >= HEARD_SHARE) heardAt[listen.trackId] = listen.startedAt
    }
    val known = signalsIn(signals)
    known.forEach { (signal, row) ->
        if (!signal.isStanding) add(row.trackId, signal.value, signal.weight * row.strength * fadeOf(row.at, now))
    }
    val keptOut = HashSet<Long>()
    known.forEach { (signal, row) ->
        when (signal) {
            TasteSignal.KEPT_OUT_OF_SHUFFLE -> keptOut += row.trackId
            TasteSignal.LET_INTO_SHUFFLE -> keptOut -= row.trackId
            else -> Unit
        }
    }
    return Tastes(
        points = points,
        evidence = evidence,
        lastHeardAt = listens.associate { it.trackId to it.startedAt },
        starts = startsOf(points, evidence, companionsIn(listens), tracksById),
        keptOut = keptOut,
    )
}

/**
 * Where each of [tracksById]'s songs starts from: the average of how its artists, its genre and its [companions] are liked,
 * each without the song itself - only those anything is known of. None known, it is left to start neutral.
 */
private fun startsOf(
    points: Map<Long, Double>,
    evidence: Map<Long, Double>,
    companions: Map<Long, Set<Long>>,
    tracksById: Map<Long, Track>,
): Map<Long, Double> {
    val songs = tracksById.values.filter { !it.isVideo }
    fun Track.artistKeys() = if (artist == UnknownNames.ARTIST) emptyList() else artistIds
    fun Track.genreKeys() = if (genre == UnknownNames.GENRE) emptyList() else genreIds
    val artistPoints = HashMap<Long, Double>()
    val artistEvidence = HashMap<Long, Double>()
    val genrePoints = HashMap<Long, Double>()
    val genreEvidence = HashMap<Long, Double>()
    for (song in songs) {
        val songEvidence = evidence[song.id] ?: continue
        val songPoints = points.getValue(song.id)
        song.artistKeys().forEach {
            artistPoints.merge(it, songPoints, Double::plus)
            artistEvidence.merge(it, songEvidence, Double::plus)
        }
        song.genreKeys().forEach {
            genrePoints.merge(it, songPoints, Double::plus)
            genreEvidence.merge(it, songEvidence, Double::plus)
        }
    }
    val starts = HashMap<Long, Double>()
    for (song in songs) {
        val ownPoints = points[song.id] ?: 0.0
        val ownEvidence = evidence[song.id] ?: 0.0
        val groups = buildList {
            song.artistKeys().mapTo(this) { (artistPoints[it] ?: 0.0) - ownPoints to (artistEvidence[it] ?: 0.0) - ownEvidence }
            song.genreKeys().mapTo(this) { (genrePoints[it] ?: 0.0) - ownPoints to (genreEvidence[it] ?: 0.0) - ownEvidence }
            companions[song.id]?.let { ids -> add(ids.sumOf { points[it] ?: 0.0 } to ids.sumOf { evidence[it] ?: 0.0 }) }
        }
        val liked = groups.filter { (_, groupEvidence) -> groupEvidence > 1e-9 }.map { (groupPoints, groupEvidence) -> pooled(groupPoints, groupEvidence) }
        if (liked.isNotEmpty()) starts[song.id] = NEUTRAL_SCORE + (liked.average() - NEUTRAL_SCORE) * KIN_TRUST
    }
    return starts
}

/** For each song heard through, the songs heard through up to [COMPANION_REACH] either side of it in the same sitting. */
private fun companionsIn(listens: List<ListenEntity>): Map<Long, Set<Long>> {
    val companions = HashMap<Long, MutableSet<Long>>()
    val sitting = ArrayList<Long>()
    fun endSitting() {
        sitting.forEachIndexed { index, id ->
            val near = sitting.subList(maxOf(0, index - COMPANION_REACH), minOf(sitting.size, index + COMPANION_REACH + 1))
            companions.getOrPut(id, ::HashSet).addAll(near.filter { it != id })
        }
        sitting.clear()
    }
    var lastEnd = 0L
    for (listen in listens) {
        if (listen.startedAt - lastEnd > SITTING_GAP_MS) endSitting()
        lastEnd = maxOf(lastEnd, listen.startedAt + listen.listenedMs)
        if (listen.heardShare >= HEARD_SHARE) sitting += listen.trackId
    }
    endSitting()
    return companions
}

/** How much something done at [at] still counts at [now]: half as much every [HALF_LIFE_MS]. */
private fun fadeOf(at: Long, now: Long): Double = 0.5.pow((now - at).coerceAtLeast(0) / HALF_LIFE_MS)

/**
 * The [signals] - oldest first - that say something, each with what it is: a song taken out of Favorites only to be put back
 * within [RE_FAVORITE_MS] was being moved, so that taking out says nothing. One of a kind no longer known is left out.
 */
private fun signalsIn(signals: List<TasteSignalEntity>): List<Pair<TasteSignal, TasteSignalEntity>> {
    val known = signals.mapNotNull { row -> TasteSignal.entries.firstOrNull { it.name == row.kind }?.let { it to row } }
    val putBack = HashSet<TasteSignalEntity>()
    val takenOut = HashMap<Long, TasteSignalEntity>()
    for ((signal, row) in known) {
        when (signal) {
            TasteSignal.UNFAVORITED -> takenOut[row.trackId] = row
            TasteSignal.FAVORITED -> takenOut.remove(row.trackId)?.takeIf { row.at - it.at <= RE_FAVORITE_MS }?.let(putBack::add)
            else -> Unit
        }
    }
    return known.filterNot { (_, row) -> row in putBack }
}

/** Which of [listens] were skipped past while looking for a song. */
private fun searchesIn(listens: List<ListenEntity>): Set<Int> {
    val searching = HashSet<Int>()
    val run = ArrayList<Int>()
    fun endRun() {
        if (run.size >= SEARCH_RUN_LENGTH) searching += run
        run.clear()
    }
    listens.forEachIndexed { index, listen ->
        val previous = run.lastOrNull()?.let(listens::get)
        if (previous != null && listen.startedAt - (previous.startedAt + previous.listenedMs) > SEARCH_GAP_MS) endRun()
        if (listen.isSkipped && !listen.isChosen && listen.heardShare < QUICK_SKIP_SHARE) run += index else endRun()
    }
    endRun()
    return searching
}

/**
 * A random order over as many items as [weights], each once: the heavier one is, the sooner it tends to come. The same artist -
 * one of [artists], null where none is known - comes twice in a row only where no other is near.
 */
fun shuffledByWeight(weights: List<Double>, artists: List<Long?>, random: Random = Random): List<Int> {
    val keys = weights.map { -ln(1.0 - random.nextDouble()) / it }
    val order = weights.indices.sortedBy { keys[it] }.toMutableList()
    for (position in 1 until order.size) {
        val before = artists[order[position - 1]] ?: continue
        if (artists[order[position]] != before) continue
        val other = (position + 1..minOf(position + ARTIST_LOOK_AHEAD, order.lastIndex)).firstOrNull { artists[order[it]] != before } ?: continue
        order.add(position, order.removeAt(other))
    }
    return order
}
