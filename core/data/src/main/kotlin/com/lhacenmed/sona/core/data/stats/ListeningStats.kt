package com.lhacenmed.sona.core.data.stats

import com.lhacenmed.sona.core.model.Track
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Which kinds of item Listening stats counts. */
enum class StatsMedia { ALL, SONGS, VIDEOS }

/** One listen, on the [day] and [hour] it was where the user was. */
data class Listen(
    val trackId: Long,
    val startedAt: Long,
    val day: LocalDate,
    val hour: Int,
    val listenedMs: Long,
    val isPlay: Boolean,
    val isVideo: Boolean,
)

/** Everything ever heard, as the numbers are worked out from it. [undatedPlays] are from before dates were kept, by track. */
data class ListeningRecord(
    val listens: List<Listen> = emptyList(),
    val undatedPlays: Map<Long, Int> = emptyMap(),
)

/** Something ranked, named by its [id] - a track's, an artist's, an album's or a genre's. */
data class Ranked(val id: Long, val plays: Int)

/** One of the chart's bars: the time listened on [days]. */
data class StatsBar(val days: StatsPeriod, val listenedMs: Long, val isNow: Boolean, val isFuture: Boolean)

/** A track come back to after a long while: last played before on [lastDay]. */
data class CameBack(val trackId: Long, val lastDay: LocalDate)

/** Every number Listening stats shows for one period. */
data class ListeningStats(
    val listenedMs: Long,
    val listenCount: Int,
    val plays: Int,
    /** The time listened in the period before, or null where nothing was listened to then. */
    val earlierMs: Long?,
    val hasEarlierListens: Boolean,
    val bars: List<StatsBar>,
    /** How many listens began in each hour of the day. */
    val hours: List<Int>,
    val songs: List<Ranked>,
    val videos: List<Ranked>,
    val artists: List<Ranked>,
    val albums: List<Ranked>,
    val genres: List<Ranked>,
    /** The tracks first played in this period, the latest first. */
    val newTrackIds: List<Long>,
    val cameBack: CameBack?,
    /** Plays from before dates were kept, counted in All time alone. */
    val undatedPlays: Int,
    /** The day dates began. */
    val firstDay: LocalDate?,
)

/** How long a track must have been left for playing it again to be coming back to it. */
private const val CameBackAfterDays = 60L

/**
 * [period]'s numbers out of [record], of the [media] asked for. Time and plays are of everything heard, files deleted since
 * included; what is ranked, new or come back to is what [tracksById] still holds.
 */
fun listeningStatsOf(
    record: ListeningRecord,
    tracksById: Map<Long, Track>,
    period: StatsPeriod,
    media: StatsMedia,
    today: LocalDate,
): ListeningStats {
    fun isOfMedia(isVideo: Boolean) = media == StatsMedia.ALL || isVideo == (media == StatsMedia.VIDEOS)

    val listens = record.listens.filter { isOfMedia(it.isVideo) }
    val heard = listens.filter { it.day in period }
    val isAllTime = period.span == StatsSpan.ALL_TIME
    val undated = if (isAllTime) record.undatedPlays.filterKeys { id -> tracksById[id]?.let { isOfMedia(it.isVideo) } == true } else emptyMap()

    val plays = HashMap<Long, Int>()
    fun add(trackId: Long, amount: Int) {
        val track = tracksById[trackId] ?: return
        if (isOfMedia(track.isVideo)) plays.merge(trackId, amount, Int::plus)
    }
    heard.forEach { if (it.isPlay) add(it.trackId, 1) }
    undated.forEach { (trackId, count) -> add(trackId, count) }

    fun ranked(amounts: Map<Long, Int>): List<Ranked> = amounts
        .map { (id, amount) -> Ranked(id, amount) }
        .sortedWith(compareByDescending<Ranked> { it.plays }.thenBy { it.id })

    fun rankedBy(keysOf: (Track) -> Iterable<Long>): List<Ranked> {
        val amounts = HashMap<Long, Int>()
        plays.forEach { (trackId, amount) ->
            keysOf(tracksById.getValue(trackId)).forEach { key -> amounts.merge(key, amount, Int::plus) }
        }
        return ranked(amounts)
    }

    val earlier = if (isAllTime) emptyList() else period.earlier().let { before -> listens.filter { it.day in before } }
    val perBar = period.bars().map { days ->
        StatsBar(
            days = days,
            listenedMs = heard.sumOf { if (it.day in days) it.listenedMs else 0L },
            isNow = today in days,
            isFuture = days.start > today,
        )
    }

    val byTrack = listens.groupBy { it.trackId }
    val heardIds = heard.mapTo(LinkedHashSet()) { it.trackId }.filter { it in tracksById }
    val newTrackIds = if (isAllTime) {
        emptyList()
    } else {
        heardIds.filter { id -> id !in record.undatedPlays && byTrack.getValue(id).minBy { it.startedAt }.day in period }
            .filter { id -> media == StatsMedia.VIDEOS || !tracksById.getValue(id).isVideo }
            .sortedByDescending { id -> byTrack.getValue(id).minOf { it.startedAt } }
    }
    val cameBack = if (isAllTime) null else {
        heardIds.mapNotNull { id ->
            val ofTrack = byTrack.getValue(id)
            val lastDay = ofTrack.filter { it.day < period.start }.maxByOrNull { it.startedAt }?.day ?: return@mapNotNull null
            val backOn = ofTrack.filter { it.day in period }.minBy { it.startedAt }.day
            CameBack(id, lastDay).takeIf { ChronoUnit.DAYS.between(lastDay, backOn) >= CameBackAfterDays }
        }.maxByOrNull { plays[it.trackId] ?: 0 }
    }

    val hours = IntArray(24)
    heard.forEach { hours[it.hour]++ }
    val undatedPlays = undated.values.sum()
    return ListeningStats(
        listenedMs = heard.sumOf { it.listenedMs },
        listenCount = heard.size,
        plays = heard.count { it.isPlay } + undatedPlays,
        earlierMs = earlier.takeIf { it.isNotEmpty() }?.sumOf { it.listenedMs },
        hasEarlierListens = !isAllTime && listens.any { it.day < period.start },
        bars = perBar,
        hours = hours.toList(),
        songs = ranked(plays.filterKeys { !tracksById.getValue(it).isVideo }),
        videos = ranked(plays.filterKeys { tracksById.getValue(it).isVideo }),
        artists = rankedBy { it.artistIds },
        albums = rankedBy { listOf(it.albumId) },
        genres = rankedBy { listOfNotNull(it.genreId) },
        newTrackIds = newTrackIds,
        cameBack = cameBack,
        undatedPlays = undatedPlays,
        firstDay = record.listens.minByOrNull { it.startedAt }?.day,
    )
}
