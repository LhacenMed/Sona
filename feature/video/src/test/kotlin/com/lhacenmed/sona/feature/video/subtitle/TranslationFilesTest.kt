package com.lhacenmed.sona.feature.video.subtitle

import com.lhacenmed.sona.core.model.VideoSubtitle
import com.lhacenmed.sona.core.model.VideoSubtitleStore
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationFilesTest {

    private val store = object : VideoSubtitleStore {
        override val directory: File = Files.createTempDirectory("subtitles").toFile()
        override suspend fun read(videoId: Long) = VideoSubtitle()
        override suspend fun write(videoId: Long, subtitle: VideoSubtitle) = Unit
    }

    @Test
    fun `a video's translations are its own, by language, apart from its attached file and other videos'`() {
        val attached = store.attachedFile(7, "Film.srt").apply { writeText("a") }
        val french = store.translationFile(7, "fr").apply { writeText("f") }
        store.translationFile(17, "fr").writeText("other")
        File(store.directory, "7.fr.srt.incoming").writeText("half")

        assertEquals(mapOf("fr" to french), store.translationFiles(7))

        store.deleteFiles(7)
        assertFalse(attached.exists())
        assertFalse(french.exists())
        assertTrue(store.translationFile(17, "fr").exists())
    }
}
