package com.lhacenmed.sona.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNameTest {

    @Test
    fun aNameHoldsOnlyWhatStorageTakes() {
        assertEquals("AC_DC_ Live", "AC/DC: Live ".toFileName())
        // Numbers and signs of the title's own stay.
        assertEquals("7 rings [Remix] (2019)", "7 rings [Remix] (2019)".toFileName())
        assertEquals("download", "  ".toFileName())
    }

    @Test
    fun aLongNameIsCutByItsBytesAndNeverThroughALetter() {
        listOf("a", "ع", "日", "😀").forEach { letter ->
            val name = letter.repeat(300).toFileName()
            assertTrue(name.toByteArray().size in 197..200)
            assertEquals("", name.replace(letter, ""))
        }
    }
}
