package com.lhacenmed.sona.core.data.taste

import com.lhacenmed.sona.core.database.entity.ListenEntity
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

// Every number taste is tuned by stands here.

private const val DayMs = 24L * 60 * 60 * 1000

/** The score of a song nothing is known of, and how many listens' worth of it every song starts with: one skip barely moves it. */
private const val NeutralScore = 0.5
private const val NeutralListens = 6.0

/** How long it takes a listen to count half as much, and how far back any is looked at. */
private const val HalfLifeMs = 180.0 * DayMs
internal const val TasteWindowMs = 730L * DayMs

private const val ChosenBonus = 0.5

/** What a favorite starts from instead: where little is known of it the heart speaks, then how it is listened to does. */
private const val FavoriteScore = 0.75

/** Plays from before dates were kept speak for a song as this many listens right through, at most. */
private const val MaxUndatedListens = 5

/** A skip this early in a song, [SearchRunLength] of them back to back, is looking for a song rather than disliking these. */
private const val QuickSkipShare = 0.25f
private const val SearchRunLength = 3
private const val SearchGapMs = 10_000L
private const val SearchEvidence = 0.1

/** Skipping a song heard this recently is being tired of it, and shuffle holds it back as long. */
private const val RestMs = DayMs
private const val HeardShare = 0.5f
private const val RestedLeast = 0.1

/** How much likelier than a neutral song the most liked is to come up, and the least liked less likely: reached a whole point away. */
private const val MaxLift = 4.0

/** How far ahead another artist is looked for, so one is not heard twice in a row. */
private const val ArtistLookAhead = 10

/**
 * How much each song is liked, learned from how it is listened to: the average of what its listens say rather than a total, so
 * playing a song more does not by itself raise it, and its old listens fade.
 */
class Tastes internal constructor(
    private val points: Map<Long, Double> = emptyMap(),
    private val evidence: Map<Long, Double> = emptyMap(),
    private val lastHeardAt: Map<Long, Long> = emptyMap(),
) {
    /** How likely [trackId] is to come up next to a neutral song's 1: at most [MaxLift], never none - less while just heard. */
    fun weightOf(trackId: Long, isFavorite: Boolean, now: Long): Double {
        val start = if (isFavorite) FavoriteScore else NeutralScore
        val score = (start * NeutralListens + (points[trackId] ?: 0.0)) / (NeutralListens + (evidence[trackId] ?: 0.0))
        val lift = MaxLift.pow(score - NeutralScore)
        val sinceHeard = lastHeardAt[trackId]?.let { now - it } ?: RestMs
        return lift * (sinceHeard.toDouble() / RestMs).coerceIn(RestedLeast, 1.0)
    }
}

/** What [listens] - songs', oldest first - and [undatedPlays], by track, say as of [now]. */
fun tastesOf(listens: List<ListenEntity>, undatedPlays: Map<Long, Int>, now: Long): Tastes {
    val points = HashMap<Long, Double>()
    val evidence = HashMap<Long, Double>()
    fun add(trackId: Long, value: Double, weight: Double) {
        points.merge(trackId, value * weight, Double::plus)
        evidence.merge(trackId, weight, Double::plus)
    }
    undatedPlays.forEach { (trackId, plays) -> add(trackId, 1.0, minOf(plays, MaxUndatedListens).toDouble()) }

    val searching = searchesIn(listens)
    val heardAt = HashMap<Long, Long>()
    listens.forEachIndexed { index, listen ->
        val share = listen.heardShare.toDouble()
        // Skipped though it came up by itself: the one thing that can speak against a song.
        val isPassedOver = listen.isSkipped && !listen.isChosen
        val isTired = isPassedOver && heardAt[listen.trackId]?.let { listen.startedAt - it < RestMs } == true
        val value = (if (isPassedOver && share < 0.5) 2 * share - 0.5 else maxOf(share, NeutralScore)) + if (listen.isChosen) ChosenBonus else 0.0
        val weight = when {
            isTired -> 0.0
            index in searching -> SearchEvidence
            isPassedOver -> 1.0
            // Stopped, or the app closed: it says as much as was heard.
            else -> share
        }
        val fade = 0.5.pow((now - listen.startedAt).coerceAtLeast(0) / HalfLifeMs)
        add(listen.trackId, value, weight * fade)
        if (listen.heardShare >= HeardShare) heardAt[listen.trackId] = listen.startedAt
    }
    return Tastes(
        points = points,
        evidence = evidence,
        lastHeardAt = listens.associate { it.trackId to it.startedAt },
    )
}

/** Which of [listens] were skipped past while looking for a song. */
private fun searchesIn(listens: List<ListenEntity>): Set<Int> {
    val searching = HashSet<Int>()
    val run = ArrayList<Int>()
    fun endRun() {
        if (run.size >= SearchRunLength) searching += run
        run.clear()
    }
    listens.forEachIndexed { index, listen ->
        val previous = run.lastOrNull()?.let(listens::get)
        if (previous != null && listen.startedAt - (previous.startedAt + previous.listenedMs) > SearchGapMs) endRun()
        if (listen.isSkipped && !listen.isChosen && listen.heardShare < QuickSkipShare) run += index else endRun()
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
        val other = (position + 1..minOf(position + ArtistLookAhead, order.lastIndex)).firstOrNull { artists[order[it]] != before } ?: continue
        order.add(position, order.removeAt(other))
    }
    return order
}
