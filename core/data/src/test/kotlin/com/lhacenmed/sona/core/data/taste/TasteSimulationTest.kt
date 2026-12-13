package com.lhacenmed.sona.core.data.taste

import com.lhacenmed.sona.core.database.entity.ListenEntity
import com.lhacenmed.sona.core.database.entity.TasteSignalEntity
import com.lhacenmed.sona.core.model.Track
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A listener whose real taste is known, listening as people do for three months - shuffling, skipping what they do not care
 * for, sometimes hearing a loved song out, sometimes skipping it, picking songs, hearting a few - and what taste learns of them
 * set against what they really like.
 */
class TasteSimulationTest {

    private enum class Feeling(val skips: Double) { LOVE(0.05), LIKE(0.15), MEH(0.45), DISLIKE(0.85) }

    private class Song(val track: Track, val affinity: Double, val isNew: Boolean) {
        val feeling = when {
            affinity > 0.7 -> Feeling.LOVE
            affinity > 0.2 -> Feeling.LIKE
            affinity > -0.3 -> Feeling.MEH
            else -> Feeling.DISLIKE
        }
    }

    private val day = 86_400_000L
    private val songMs = 200_000L

    private class Library(val songs: List<Song>, val artistAffinity: Map<Long, Int>) {
        val tracksById = songs.associate { it.track.id to it.track }
    }

    private fun library(random: Random): Library {
        val artistAffinity = (1L..12L).associateWith { listOf(-1, 0, 1)[random.nextInt(3)] }
        val songs = artistAffinity.flatMap { (artist, mood) ->
            (0 until 10).map { index ->
                val id = artist * 100 + index
                val track = Track(
                    id = id, mediaStoreId = id, title = "s$id", artist = "a$artist", artistId = artist, album = "b$artist",
                    albumId = artist, genre = null, genreId = null, path = "/$id", folderPath = "/", durationMs = songMs,
                    trackNumber = null, discNumber = null, year = null, dateAddedSeconds = 0L, coverArtUri = null,
                    isManuallyScanned = false, isVideo = false,
                )
                // Two of each artist's songs only just added: never heard, what their artist is liked for has to speak for them.
                Song(track, mood * 0.6 + random.nextGaussian() * 0.45, isNew = index >= 8)
            }
        }
        return Library(songs, artistAffinity)
    }

    private fun Random.nextGaussian(): Double {
        // Box-Muller.
        val u = 1.0 - nextDouble()
        return sqrt(-2 * kotlin.math.ln(u)) * kotlin.math.cos(2 * Math.PI * nextDouble())
    }

    private class History(val listens: MutableList<ListenEntity> = ArrayList(), val signals: MutableList<TasteSignalEntity> = ArrayList())

    /** Three months of listening, [isActive] - a user who also hearts, queues and replays - or only listening. */
    private fun listen(library: Library, random: Random, isActive: Boolean, days: Int = 90): Pair<History, Long> {
        val history = History()
        val heard = library.songs.filterNot { it.isNew }
        val timesHeard = HashMap<Long, Int>()
        val favorites = HashSet<Long>()
        val start = 1_000L * day
        for (d in 0 until days) {
            val dayStart = start + d * day
            val tastes = tastesOf(history.listens, emptyMap(), dayStart, history.signals.sortedBy { it.at }, library.tracksById)
            repeat(2) { sitting ->
                var at = dayStart + (9 + sitting * 10) * 3_600_000L
                val order = shuffledByWeight(heard.map { tastes.weightOf(it.track.id, it.track.id in favorites, at) }, heard.map { it.track.artistId }, random)
                val queue = ArrayDeque(order.take(12).map { heard[it] })
                while (queue.isNotEmpty()) {
                    var song = queue.removeFirst()
                    var isChosen = false
                    // Now and then they go and pick a song they love instead.
                    if (random.nextDouble() < 0.12) {
                        song = heard.filter { it.feeling == Feeling.LOVE || (it.feeling == Feeling.LIKE && random.nextBoolean()) }.random(random)
                        isChosen = true
                    }
                    val skips = !isChosen && random.nextDouble() < song.feeling.skips
                    val share = if (skips) random.nextDouble(0.02, 0.2) else if (song.feeling == Feeling.MEH) random.nextDouble(0.6, 1.0) else 1.0
                    val id = song.track.id
                    history.listens += ListenEntity(id, at, 0, (share * songMs).toLong(), isPlay = true, isVideo = false, heardShare = share.toFloat(), isChosen = isChosen, isSkipped = skips)
                    timesHeard.merge(id, 1, Int::plus)
                    if (isActive) {
                        fun signal(kind: TasteSignal, offsetMs: Long = 0) = run { history.signals += TasteSignalEntity(id, at + offsetMs, kind.name, 1f) }
                        when (song.feeling) {
                            Feeling.LOVE -> {
                                if (id !in favorites && timesHeard.getValue(id) >= 3 && random.nextDouble() < 0.3) {
                                    favorites += id
                                    signal(TasteSignal.FAVORITED)
                                } else if (id in favorites && random.nextDouble() < 0.03) {
                                    // Taken out and put back, to be on top of Favorites.
                                    signal(TasteSignal.UNFAVORITED)
                                    signal(TasteSignal.FAVORITED, 30_000)
                                }
                                if (!skips && random.nextDouble() < 0.1) signal(TasteSignal.REPLAYED, 60_000)
                                if (random.nextDouble() < 0.05) signal(TasteSignal.PLAYLIST_ADDED)
                            }
                            Feeling.LIKE -> if (random.nextDouble() < 0.03) signal(TasteSignal.PLAYLIST_ADDED)
                            Feeling.MEH -> Unit
                            Feeling.DISLIKE -> if (timesHeard.getValue(id) == 6 && random.nextDouble() < 0.3) signal(TasteSignal.PLAYED_LESS)
                        }
                        // A loved song asked to play next.
                        if (random.nextDouble() < 0.08) {
                            val next = heard.filter { it.feeling == Feeling.LOVE }.random(random)
                            history.signals += TasteSignalEntity(next.track.id, at + 1_000, TasteSignal.QUEUED_NEXT.name, 1f)
                            queue.addFirst(next)
                        }
                    }
                    at += (share * songMs).toLong() + 2_000
                }
            }
        }
        return history to start + days * day
    }

    private fun spearman(xs: List<Double>, ys: List<Double>): Double {
        fun ranks(values: List<Double>): List<Double> {
            val order = values.indices.sortedBy { values[it] }
            val ranks = DoubleArray(values.size)
            order.forEachIndexed { rank, index -> ranks[index] = rank.toDouble() }
            return ranks.toList()
        }
        val rx = ranks(xs)
        val ry = ranks(ys)
        val mx = rx.average()
        val my = ry.average()
        val cov = rx.indices.sumOf { (rx[it] - mx) * (ry[it] - my) }
        return cov / sqrt(rx.sumOf { (it - mx) * (it - mx) } * ry.sumOf { (it - my) * (it - my) })
    }

    private class Outcome(val correlation: Double, val topLiked: Int, val bottomNotLiked: Int, val lovedPosition: Double, val dislikedPosition: Double, val newLoved: Double, val newDisliked: Double)

    private fun outcome(seed: Int, isActive: Boolean): Outcome {
        val random = Random(seed)
        val library = library(random)
        val (history, now) = listen(library, random, isActive)
        val favorites = history.signals.filter { it.kind == TasteSignal.FAVORITED.name }.map { it.trackId }.toSet()
        val tastes = tastesOf(history.listens, emptyMap(), now, history.signals.sortedBy { it.at }, library.tracksById)
        val heard = library.songs.filterNot { it.isNew }
        val liking = heard.map { tastes.likingOf(it.track.id, it.track.id in favorites) }
        val ranked = heard.indices.sortedByDescending { liking[it] }.map { heard[it] }

        // Where loved and disliked songs come in a fresh shuffle of everything heard, 0 first and 1 last, over many shuffles.
        val positions = HashMap<Feeling, MutableList<Double>>()
        repeat(300) {
            val order = shuffledByWeight(heard.map { tastes.weightOf(it.track.id, it.track.id in favorites, now + day) }, heard.map { it.track.artistId }, random)
            order.forEachIndexed { position, index -> positions.getOrPut(heard[index].feeling, ::ArrayList) += position.toDouble() / order.lastIndex }
        }
        val newSongs = library.songs.filter { it.isNew }
        fun newLiking(mood: Int) = newSongs.filter { library.artistAffinity[it.track.artistId] == mood }.map { tastes.likingOf(it.track.id, false) }.average()
        return Outcome(
            correlation = spearman(heard.map { it.affinity }, liking),
            topLiked = ranked.take(15).count { it.feeling == Feeling.LOVE || it.feeling == Feeling.LIKE },
            bottomNotLiked = ranked.takeLast(15).count { it.feeling == Feeling.MEH || it.feeling == Feeling.DISLIKE },
            lovedPosition = positions[Feeling.LOVE].orEmpty().average(),
            dislikedPosition = positions[Feeling.DISLIKE].orEmpty().average(),
            newLoved = newLiking(1),
            newDisliked = newLiking(-1),
        )
    }

    private fun assertUnderstood(isActive: Boolean, minCorrelation: Double) {
        // Several listeners, so no one lucky draw passes it.
        for (seed in 1..5) {
            val outcome = outcome(seed, isActive)
            val report = "seed $seed active=$isActive: correlation=%.2f top15 liked=${outcome.topLiked} bottom15 not liked=${outcome.bottomNotLiked} " +
                "loved at %.2f disliked at %.2f new by loved artist %.3f by disliked %.3f"
            println(report.format(outcome.correlation, outcome.lovedPosition, outcome.dislikedPosition, outcome.newLoved, outcome.newDisliked))
            assertTrue("seed $seed: what is liked is learned", outcome.correlation >= minCorrelation)
            assertTrue("seed $seed: the most liked are liked", outcome.topLiked >= 13)
            assertTrue("seed $seed: the least liked are not", outcome.bottomNotLiked >= 13)
            assertTrue("seed $seed: loved songs come sooner", outcome.dislikedPosition - outcome.lovedPosition >= 0.2)
            if (!outcome.newLoved.isNaN() && !outcome.newDisliked.isNaN()) {
                assertTrue("seed $seed: a new song of a loved artist starts higher", outcome.newLoved > outcome.newDisliked)
            }
        }
    }

    @Test
    fun `a listener who hearts, queues and replays is understood`() = assertUnderstood(isActive = true, minCorrelation = 0.75)

    @Test
    fun `a listener who only listens is understood from listening alone`() = assertUnderstood(isActive = false, minCorrelation = 0.7)
}
