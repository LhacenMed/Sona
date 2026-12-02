package com.lhacenmed.sona.feature.video.subtitle

import androidx.media3.common.C
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream

class BufferedChannelReaderTest {

    private val bytes = ByteArray(1_300_000) { (it * 31 % 251).toByte() }

    private fun withReader(block: (BufferedChannelReader) -> Unit) {
        val file = File.createTempFile("reader", ".bin").apply { writeBytes(bytes); deleteOnExit() }
        FileInputStream(file).channel.use { block(BufferedChannelReader(it)) }
    }

    private fun BufferedChannelReader.readAll(step: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(step)
        while (true) {
            val read = read(chunk, 0, step)
            if (read == C.RESULT_END_OF_INPUT) return out.toByteArray()
            out.write(chunk, 0, read)
        }
    }

    @Test
    fun `small reads and reads larger than its buffer give the file as it is, then its end`() {
        for (step in listOf(1, 4096, 777_777, 2_000_000)) {
            withReader { reader -> assertArrayEquals("step $step", bytes, reader.readAll(step)) }
        }
    }

    @Test
    fun `a seek reads on from there, nothing read ahead of the old place given`() {
        withReader { reader ->
            reader.read(ByteArray(10), 0, 10)
            reader.seekTo(1_000_000)
            val next = ByteArray(5)
            assertEquals(5, reader.read(next, 0, 5))
            assertArrayEquals(bytes.copyOfRange(1_000_000, 1_000_005), next)
        }
    }
}
