package com.lhacenmed.sona.feature.tageditor.lyrics

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTranslationTest {

    private val upperCase: suspend (List<String>, String) -> List<String>? = { texts, _ -> texts.map(String::uppercase) }

    @Test
    fun `every line is translated once, blank ones left out`() = runBlocking {
        var asked = emptyList<String>()
        val translation = translatedLines(listOf("hello", "", "goodbye", "hello"), "fr") { texts, _ -> asked = texts; upperCase(texts, "fr") }
        assertEquals(listOf("hello", "goodbye"), asked)
        assertEquals(mapOf("hello" to "HELLO", "goodbye" to "GOODBYE"), translation)
    }

    @Test
    fun `none to translate, or none translated, gives no translation`() = runBlocking {
        assertNull(translatedLines(listOf("", " "), "fr", upperCase))
        assertNull(translatedLines(listOf("hi"), "fr") { _, _ -> null })
    }
}
