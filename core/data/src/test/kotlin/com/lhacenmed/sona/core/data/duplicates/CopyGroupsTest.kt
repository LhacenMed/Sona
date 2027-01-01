package com.lhacenmed.sona.core.data.duplicates

import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyGroupsTest {

    private val noUse = CopyUse(emptySet(), emptyMap())

    private fun song(id: Long, kilobits: Int = 128, path: String = "/Music/$id.mp3", artist: String = "Artist", width: Int = 0) = Track(
        id = id, mediaStoreId = id, title = "Song", artist = artist, artistId = 1, album = "", albumId = 1, genre = null, genreId = null, path = path,
        folderPath = "", durationMs = 200_000, trackNumber = null, discNumber = null, year = null, dateAddedSeconds = id, coverArtUri = null,
        isManuallyScanned = false, isVideo = width > 0, width = width, height = width, sizeBytes = kilobits * 25_000L,
    )

    private fun best(vararg songs: Track, use: CopyUse = noUse) = songs.toList().bestFirst(use).first().id

    @Test
    fun `the best copy to hear is kept, then the one used, then the one with the music`() {
        assertEquals(2, best(song(1, kilobits = 128), song(2, kilobits = 320)))
        assertEquals(1, best(song(1, kilobits = 900, path = "/Music/1.flac"), song(2, kilobits = 320)))
        // As good to the ear in fewer kilobits, it is not what decides.
        assertEquals(1, best(song(1, kilobits = 128, path = "/Music/1.opus"), song(2, kilobits = 192)))
        assertEquals(2, best(song(1, artist = UnknownNames.ARTIST), song(2)))
        assertEquals(2, best(song(1), song(2), use = CopyUse(setOf(2), emptyMap())))
        assertEquals(2, best(song(1), song(2), use = CopyUse(emptySet(), mapOf(1L to 3, 2L to 40))))
        assertEquals(2, best(song(1, path = "/storage/Android/media/com.whatsapp/1.mp3"), song(2)))
        assertEquals(1, best(song(2), song(1)))
        assertEquals(1, best(song(1, kilobits = 2000, width = 1080), song(2, kilobits = 9000, width = 480)))
    }

    @Test
    fun `tracks alike through another are one group, as sure as its least sure`() {
        val songs = (1L..6L).map { song(it) }
        val groups = groupsOf(songs, listOf(Likeness(1, 2, 99), Likeness(2, 3, 91), Likeness(5, 6, 97), Likeness(1, 3, 88)), noUse)
        assertEquals(mapOf(setOf(1L, 2L, 3L) to 91, setOf(5L, 6L) to 97), groups.associate { group -> group.tracks.mapTo(HashSet()) { it.id } to group.matchPercent })
    }

    @Test
    fun `a song saying it is another version is another`() {
        fun named(name: String) = song(1, path = "/Music/$name.mp3").versionWords()
        assertEquals(named("Hello"), named("Hello (Lyrics) [Official Video]"))
        assertNotEquals(named("Hello"), named("Hello (Instrumental)"))
        assertNotEquals(named("Hello"), named("Hello - Live at Wembley"))
        assertEquals(named("Hello - Sped Up"), named("hello sped up"))
        assertEquals(named("Alive"), named("Undercover"))
        fun mayBeOne(a: Track, b: Track) = mayBeOneVersion(a, a.versionWords(), b, b.versionWords())
        val live = song(1, path = "/Music/Hello (Live).mp3")
        assertFalse(mayBeOne(live, song(2, path = "/Music/Hello.mp3")))
        // Sent with no name, it is left to what it sounds like.
        assertTrue(mayBeOne(live, song(2, path = "/WhatsApp Audio/AUD-20260425-WA0006.mp3", artist = UnknownNames.ARTIST)))
    }

    @Test
    fun `only tracks about as long are compared, and none told apart`() {
        fun long(id: Long, seconds: Int) = song(id).copy(durationMs = seconds * 1000L)
        val tracks = listOf(long(4, 300), long(1, 200), long(3, 215), long(2, 205), long(5, 0), long(6, 0))
        fun othersIn(lineup: Lineup) = lineup.placesWithOthers().associate { index -> lineup.byLength[index].id to lineup.othersAround(index).map { it.id }.toList() }
        assertEquals(mapOf(1L to listOf(2L), 2L to listOf(1L, 3L), 3L to listOf(2L)), othersIn(Lineup(tracks, 12_000) { _, _ -> true }))
        val apart = Lineup(tracks, 12_000) { a, b -> setOf(a.id, b.id) != setOf(1L, 2L) }
        assertEquals(mapOf(2L to listOf(3L), 3L to listOf(2L)), othersIn(apart))
    }

    @Test
    fun `a video looks the same in another size, and a blank frame says nothing`() {
        val frame = IntArray(FRAME_BITS_WIDTH * FRAME_BITS_HEIGHT) { (it * 37 % 256) * 0x010101 }
        val other = IntArray(frame.size) { (it * 91 % 256) * 0x010101 }
        val brighter = IntArray(frame.size) { minOf(255, (frame[it] and 0xFF) * 9 / 10 + 12) * 0x010101 }
        fun look(vararg frames: IntArray) = PicturePrint(frames.map(::frameBitsOf).toLongArray())
        assertTrue(checkNotNull(look(frame, frame).differenceFrom(look(brighter, brighter))) < 0.1f)
        assertTrue(checkNotNull(look(frame, frame).differenceFrom(look(other, other))) > 0.3f)
        assertNull(look(IntArray(frame.size)).differenceFrom(look(frame)))
    }
}
