package com.lhacenmed.sona.core.downloader

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedNamesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val names = SavedNames()

    private suspend fun nameFor(name: String, isSame: (File) -> Boolean = { false }) = names.holding(folder.root, name, isSame) { it }

    @Test
    fun aNameIsTakenOnlyByAnotherSongOrVideo() = runBlocking {
        assertEquals("First Step", nameFor("First Step"))
        folder.newFile("first step.mp3")
        folder.newFile("First Step (1).webm")
        assertEquals("First Step (2)", nameFor("First Step"))
        // The very one, downloaded again, is replaced.
        assertEquals("First Step", nameFor("First Step") { it.extension == "mp3" })
        // Lyrics and covers of its own take no name from it.
        folder.newFile("Mountains.lrc")
        folder.newFile("Mountains.jpg")
        assertEquals("Mountains", nameFor("Mountains"))
    }

    @Test
    fun twoOfOneNameDownloadingAtOnceAreTwoFiles() = runBlocking {
        names.holding(folder.root, "Intro", { false }) { first ->
            assertEquals("Intro", first)
            assertEquals("Intro (1)", nameFor("intro").replaceFirstChar(Char::uppercase))
        }
        // Free again once it is over, saved or not.
        assertEquals("Intro", nameFor("Intro"))
    }
}
