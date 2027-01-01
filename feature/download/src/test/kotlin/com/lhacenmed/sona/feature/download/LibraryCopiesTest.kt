package com.lhacenmed.sona.feature.download

import com.lhacenmed.sona.core.model.ClipRange
import com.lhacenmed.sona.core.model.DownloadChoices
import com.lhacenmed.sona.core.model.DownloadKind
import com.lhacenmed.sona.core.model.DownloadOptions
import com.lhacenmed.sona.core.model.VideoQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCopiesTest {

    @Test
    fun `a video is known by its id in every kind of YouTube link`() {
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10",
            "https://youtu.be/dQw4w9WgXcQ",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ",
            "https://music.youtube.com/watch?list=x&v=dQw4w9WgXcQ",
        ).forEach { assertEquals(it, "dQw4w9WgXcQ", videoIdOf(it)) }
    }

    @Test
    fun `a link with no video id is known by its address alone`() {
        assertNull(videoIdOf("https://soundcloud.com/artist/track"))
    }

    private fun alike(title: String, artist: String? = null, seconds: Long = 200, fileTitle: String, fileArtist: String = "<unknown>", fileName: String = fileTitle, fileSeconds: Long = 200): Int =
        likeness(title, artist, seconds, fileTitle, fileArtist, fileName, fileSeconds)

    @Test
    fun `the same recording under a video's title, or the song it is, is certain`() {
        // The song's own title and artist, as the song found for the video names them.
        assertTrue(alike("Get Lucky", "Daft Punk", fileTitle = "Get Lucky", fileArtist = "Daft Punk") >= CERTAIN_CONFIDENCE)
        // What a video adds to its title - "(Official Video)", "[Lyrics]" - says nothing of the song.
        assertTrue(alike("Imagine Dragons - Believer (Official Music Video)", fileTitle = "Believer", fileArtist = "Imagine Dragons") >= CERTAIN_CONFIDENCE)
        // A file named as yt-dlp names it, its tags empty.
        assertTrue(alike("Coldplay - Yellow", fileTitle = "Yellow [yKNxeF4KMsY]", fileName = "Coldplay - Yellow [yKNxeF4KMsY]", fileSeconds = 201) >= CERTAIN_CONFIDENCE)
        // Arabic is compared as any other script.
        assertTrue(alike("فيروز - كيفك انت", fileTitle = "كيفك انت", fileArtist = "فيروز") >= CERTAIN_CONFIDENCE)
    }

    @Test
    fun `a title sharing most of its words, or a length a little off, is likely - asked about, not taken for it`() {
        val featured = alike("Daft Punk - Get Lucky ft. Pharrell Williams, Nile Rodgers", fileTitle = "Get Lucky", fileArtist = "Daft Punk")
        assertTrue("$featured", featured in LIKELY_CONFIDENCE until CERTAIN_CONFIDENCE)
        val longer = alike("Coldplay - Yellow", fileTitle = "Yellow", fileArtist = "Coldplay", fileSeconds = 207)
        assertTrue("$longer", longer in LIKELY_CONFIDENCE until CERTAIN_CONFIDENCE)
    }

    @Test
    fun `another song of a like name, or no word shared, is not a copy whatever its length`() {
        assertTrue(alike("Daft Punk - Get Lucky", fileTitle = "Lucky", fileArtist = "Jason Mraz") < LIKELY_CONFIDENCE)
        assertEquals(0, alike("Adele - Hello", fileTitle = "Rolling in the Deep", fileArtist = "Adele"))
        assertTrue(alike("Beyoncé - Halo", fileTitle = "Halo", fileArtist = "Beyoncé", fileSeconds = 260) < LIKELY_CONFIDENCE)
    }

    @Test
    fun `two downloads of one link differ in what they save - quality, part, captions - not in what they are named`() {
        val video = DownloadChoices(kind = DownloadKind.VIDEO, videoQuality = VideoQuality.P1080)
        val form = formOf(video, DownloadOptions())
        assertEquals(form, formOf(video, DownloadOptions(fileName = "Mine")))
        assertFalse(form == formOf(video.copy(videoQuality = VideoQuality.P720), DownloadOptions()))
        assertFalse(form == formOf(video, DownloadOptions(clip = ClipRange(0, 30))))
        assertFalse(form == formOf(video, DownloadOptions(subtitleLanguages = emptyList())))
    }

    @Test
    fun `a file Sona did not save is a copy of a whole download, never of a part`() {
        val found = LibraryCopy("Yellow", "/Music/Yellow.mp3", 100)
        val audio = DownloadChoices(kind = DownloadKind.AUDIO)
        assertTrue(found.isOf(formOf(audio, DownloadOptions())))
        assertFalse(found.isOf(formOf(audio, DownloadOptions(clip = ClipRange(0, 30)))))
    }

    @Test
    fun onlyLinksOfOneVideoAreTheSame() {
        assertTrue(isSameVideo("https://youtu.be/55TYgbk4kZs?si=x", "https://www.youtube.com/watch?v=55TYgbk4kZs&list=PL1"))
        assertTrue(isSameVideo("https://example.com/v/1", "https://example.com/v/1"))
        assertFalse(isSameVideo("https://example.com/v/1", "https://example.com/v/12"))
        assertFalse(isSameVideo("https://youtu.be/55TYgbk4kZs", "https://youtu.be/55TYgbk4kZt"))
    }
}
