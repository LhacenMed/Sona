package com.lhacenmed.sona.feature.tageditor.lyrics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTranslationTest {

    private val upperCase: suspend (List<String>, String) -> List<String>? = { texts, _ -> texts.map(String::uppercase) }

    @Test
    fun `synced lyrics keep every line's time, their words translated`() = runBlocking {
        val lyrics = "[ar:Someone]\n[00:01.50]hello there\n[00:04.000]and goodbye"
        assertEquals("[00:01.500]HELLO THERE\n[00:04.000]AND GOODBYE", translatedLyrics(lyrics, "fr", upperCase))
    }

    @Test
    fun `plain lyrics stay plain, line for line`() = runBlocking {
        assertEquals("ONE\nTWO", translatedLyrics("one\n\ntwo", "fr", upperCase))
    }

    @Test
    fun `none to translate, or none translated, leaves the lyrics as they were`() = runBlocking {
        assertNull(translatedLyrics("", "fr", upperCase))
        assertNull(translatedLyrics("[00:01.00]hi", "fr") { _, _ -> null })
    }
}
