package com.lhacenmed.sona.core.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextTranslatorTest {

    @Test
    fun `each text sent comes back in its place, told its language or not`() {
        assertEquals(listOf("hola", "adiós"), translationsOf("""[["hola","en"],["adiós","en"]]""", 2))
        assertEquals(listOf("Hola", "adiós"), translationsOf("""["Hola","adiós"]""", 2))
    }

    @Test
    fun `an answer not of every text sent, or no answer at all, is no translation`() {
        assertNull(translationsOf("""[["hola","en"]]""", 2))
        assertNull(translationsOf("<html>sorry</html>", 1))
    }
}
