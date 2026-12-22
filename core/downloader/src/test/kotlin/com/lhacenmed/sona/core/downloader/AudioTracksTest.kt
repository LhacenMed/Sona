package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.model.DownloadChoices
import com.lhacenmed.sona.core.model.DownloadKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class AudioTracksTest {

    /** A format as yt-dlp lists one: a sound alone, unless it [hasPicture]. */
    private fun format(id: String, language: String?, preference: Int? = null, hasPicture: Boolean = false, bytes: Long = 100) = JSONObject()
        .put("format_id", id).put("ext", "mp4").put("protocol", "https").put("url", "https://example.com/$id")
        .put("vcodec", if (hasPicture) "avc1" else "none").put("acodec", "mp4a").put("filesize", bytes)
        .put("language", language ?: JSONObject.NULL).put("language_preference", preference ?: JSONObject.NULL)
        .apply { if (hasPicture) put("height", 360) }

    private fun video(vararg formats: JSONObject, language: String? = null): MediaInfo =
        mediaInfoOf(JSONObject().put("id", "v").put("title", "T").put("formats", JSONArray(formats.toList())).put("language", language ?: JSONObject.NULL))

    private val MediaInfo.languages get() = audioTracks.map { it.language }

    @Test
    fun `the 360p file's own word for the language is no track of its own`() {
        val info = video(format("140-0", "es", -1), format("140-1", "en-US", 10), format("18", "en", -1, hasPicture = true))
        assertEquals(listOf("en-US", "es"), info.languages)
        assertEquals("en-US", info.audioLanguageFor("en"))
    }

    @Test
    fun `a language listed by several streams, not all marked, is one track`() {
        val info = video(format("234-0", "es"), format("140-0", "es", -1), format("140-1", "en", 10))
        assertEquals(listOf(AudioTrack("en", AudioTrackKind.ORIGINAL), AudioTrack("es", AudioTrackKind.DUBBED)), info.audioTracks)
    }

    @Test
    fun `where none is marked as recorded, it is the default one, else the one yt-dlp takes`() {
        assertEquals(AudioTrack("en", AudioTrackKind.ORIGINAL), video(format("a", "es", -1), format("b", "en", 5)).audioTracks.first())
        val unmarked = video(format("a", "fr"), format("b", "de"), language = "de")
        assertEquals(AudioTrack("de", AudioTrackKind.OTHER), unmarked.audioTracks.first())
        assertEquals("de", unmarked.audioLanguageFor(null))
    }

    @Test
    fun `the default one is a dub where another is marked as recorded`() {
        assertEquals(AudioTrackKind.DUBBED, video(format("a", "es", 5), format("b", "en", 10)).audioTracks.last().kind)
    }

    @Test
    fun `picks are found under the names another read gives them, and those it lacks left out`() {
        val info = video(format("a", "en-US", 10), format("b", "es-419", -1), format("c", "he", -1), format("d", "zh-Hans", -1), format("e", "zh-Hant", -1), format("f", "en-desc", -10))
        assertEquals("es-419", info.audioLanguageFor("es"))
        assertEquals("he", info.audioLanguageFor("iw"))
        assertEquals("en-US", info.audioLanguageFor("fr"))
        assertEquals(listOf("zh-Hant", "zh-Hans", "en-desc"), info.furtherAudioLanguagesFor(listOf("zh-Hant", "hi", "en", "zh-Hans", "en-desc"), "en-US"))
        assertEquals("en-US", video(format("a", "en-US", 10), format("b", "es", -1)).audioLanguageFor("en-desc"))
    }

    @Test
    fun `one sound is nothing to pick from, and one that comes only with its picture is kept alone`() {
        assertNull(video(format("a", "en", -1), format("18", "en", -1, hasPicture = true)).audioLanguageFor("en"))
        val whole = video(format("a", "fr", hasPicture = true), format("b", "de", hasPicture = true))
        assertEquals(listOf("fr", "de"), whole.languages)
        assertFalse(whole.hasSoundsApart)
        assertEquals(emptyList<String>(), whole.furtherAudioLanguagesFor(listOf("de"), "fr"))
    }

    @Test
    fun `further sounds count towards the size`() {
        val picture = format("137", null, hasPicture = true, bytes = 1_000).put("acodec", "none")
        val info = video(picture, format("a", "en", 10), format("b", "es", -1), format("c", "fr", -1))
        val choices = DownloadChoices(kind = DownloadKind.VIDEO)
        assertEquals(1_100L, info.estimatedSizeBytes(choices))
        assertEquals(1_300L, info.estimatedSizeBytes(choices, moreLanguages = listOf("es", "fr")))
    }
}
