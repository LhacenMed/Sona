package com.lhacenmed.sona.core.data.stats

import com.lhacenmed.sona.core.database.entity.ListenEntity
import com.lhacenmed.sona.core.model.Track
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningStatsTest {

    // A Saturday, in the week of Monday the 21st.
    private val today = LocalDate.of(2026, 12, 26)
    private val week = StatsPeriod.of(StatsSpan.WEEK, today)

    private fun track(id: Long, isVideo: Boolean = false) = Track(
        id = id, mediaStoreId = id, title = "t$id", artist = "a", artistId = 10L + id % 2, album = "b", albumId = 20L, genre = null,
        genreId = null, path = "/$id", folderPath = "/", durationMs = 1L, trackNumber = null, discNumber = null, year = null,
        dateAddedSeconds = 0L, coverArtUri = null, isManuallyScanned = false, isVideo = isVideo,
    )

    private fun listen(
        trackId: Long,
        day: LocalDate,
        minutes: Int = 3,
        isPlay: Boolean = true,
        isVideo: Boolean = false,
        hour: Int = 21,
        heardShare: Float = 1f,
        isSkipped: Boolean = false,
        isChosen: Boolean = false,
    ) = Listen(
        ListenEntity(trackId, day.toEpochDay() * 86_400_000L + hour * 3_600_000L, 0, minutes * 60_000L, isPlay, isVideo, heardShare, isChosen, isSkipped),
        day,
        hour,
    )

    private val tracks = listOf(track(1), track(2), track(3, isVideo = true)).associateBy { it.id }

    private fun stats(record: ListeningRecord, period: StatsPeriod = week, media: StatsMedia = StatsMedia.ALL) =
        listeningStatsOf(record, tracks, period, media, today)

    @Test
    fun `your top ranks what is liked, not merely what is played most`() {
        val days = (0L..5L).map { today.minusDays(it) }
        val record = ListeningRecord(
            // Song 1 comes up often and is skipped at once each time; song 2, fewer times, is asked for and heard through.
            days.flatMap { listOf(listen(1, it, heardShare = 0.03f, isSkipped = true), listen(1, it, hour = 22, heardShare = 0.03f, isSkipped = true)) } +
                days.take(3).map { listen(2, it, isChosen = true) },
        )
        val songs = listeningStatsOf(record, tracks, StatsPeriod.of(StatsSpan.MONTH, today), StatsMedia.ALL, today).songs
        assertEquals(listOf(2L, 1L), songs.map { it.id })
        assertEquals(12, songs.last().plays)
    }

    @Test
    fun `plays rank, and a listen too short to be one adds time alone`() {
        val result = stats(
            ListeningRecord(listOf(listen(1, today), listen(2, today), listen(2, today.minusDays(1)), listen(1, today.minusDays(1), isPlay = false))),
        )

        assertEquals(listOf(Ranked(2L, 2), Ranked(1L, 1)), result.songs)
        assertEquals(3, result.plays)
        assertEquals(12 * 60_000L, result.listenedMs)
    }

    @Test
    fun `undated plays count in all time alone`() {
        val record = ListeningRecord(listOf(listen(1, today)), undatedPlays = mapOf(1L to 5, 99L to 7))

        assertEquals(1, stats(record).plays)
        // The one no longer in the library is not counted.
        assertEquals(6, stats(record, StatsPeriod.of(StatsSpan.ALL_TIME, today)).plays)
        assertEquals(5, stats(record, StatsPeriod.of(StatsSpan.ALL_TIME, today)).undatedPlays)
    }

    @Test
    fun `bars cover the period, today and what is to come told apart`() {
        val bars = stats(ListeningRecord(listOf(listen(1, LocalDate.of(2026, 12, 24), minutes = 5)))).bars

        assertEquals(7, bars.size)
        assertEquals(5 * 60_000L, bars[3].listenedMs)
        assertTrue(bars[5].isNow)
        assertTrue(bars[6].isFuture)
    }

    @Test
    fun `a month's weeks are cut to it, a year has twelve months`() {
        assertEquals(listOf(1, 7, 14, 21, 28), StatsPeriod.of(StatsSpan.MONTH, today).bars().map { it.start.dayOfMonth })
        assertEquals(12, StatsPeriod.of(StatsSpan.YEAR, today).bars().size)
    }

    @Test
    fun `new is first played in the period, back is played after a long while`() {
        val record = ListeningRecord(
            listOf(listen(1, today), listen(2, today.minusDays(80)), listen(2, today)),
            undatedPlays = emptyMap(),
        )

        assertEquals(listOf(1L), stats(record).newTrackIds)
        assertEquals(CameBack(2L, today.minusDays(80)), stats(record).cameBack)
        assertEquals(emptyList<Long>(), stats(record.copy(undatedPlays = mapOf(1L to 1))).newTrackIds)
    }

    @Test
    fun `the filter keeps one kind, and deleted files keep their time`() {
        val record = ListeningRecord(listOf(listen(1, today), listen(3, today, isVideo = true), listen(50, today, minutes = 10)))

        assertEquals(3 * 60_000L, stats(record, media = StatsMedia.VIDEOS).listenedMs)
        assertEquals(13 * 60_000L, stats(record, media = StatsMedia.SONGS).listenedMs)
        assertEquals(listOf(1L), stats(record, media = StatsMedia.SONGS).songs.map { it.id })
        assertNull(stats(record).earlierMs)
    }
}
