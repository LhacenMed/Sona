package com.lhacenmed.sona.core.downloader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoCaptionsTest {

    private fun lines(text: String) = listOf(CaptionLine(1_000, 2_000, text))
    private val page = mapOf("fr-FR" to lines("bonjour"), "en" to lines("hello"))
    private val translate: suspend (List<CaptionLine>) -> List<CaptionLine>? = { it.map { line -> line.copy(text = "[${line.text}]") } }
    private val heard: suspend () -> Transcript? = { Transcript(lines("hola"), "es") }

    private fun captionsIn(
        language: String,
        pageCodes: List<String> = emptyList(),
        translationSource: String? = null,
        own: List<CaptionLine>? = null,
        transcribe: (suspend () -> Transcript?)? = heard,
    ) = runBlocking { firstCaptionsIn(language, pageCodes, translationSource, page::get, { own }, translate, transcribe) }

    @Test
    fun `the page's own in the language come first, as they are`() {
        assertEquals(lines("bonjour"), captionsIn("fr", pageCodes = listOf("en", "fr-FR"), own = lines("own")))
    }

    @Test
    fun `else the video's own subtitles are translated, before the page's in another language`() {
        assertEquals(lines("[own]"), captionsIn("de", pageCodes = listOf("en"), translationSource = "en", own = lines("own")))
        assertEquals(lines("[hello]"), captionsIn("de", pageCodes = listOf("en"), translationSource = "en"))
    }

    @Test
    fun `only a video with no subtitles anywhere is transcribed, translated where spoken in another language`() {
        assertEquals(lines("hola"), captionsIn("es"))
        assertEquals(lines("[hola]"), captionsIn("de"))
        assertNull(captionsIn("de", own = emptyList(), transcribe = null))
        // Its own failing to translate - offline - is no reason to transcribe it.
        assertNull(runBlocking { firstCaptionsIn("de", emptyList(), null, page::get, { lines("own") }, { null }, heard) })
    }
}
