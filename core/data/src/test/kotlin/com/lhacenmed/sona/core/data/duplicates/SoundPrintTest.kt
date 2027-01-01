package com.lhacenmed.sona.core.data.duplicates

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class SoundPrintTest {

    /** A tune of [seed]'s own: notes with their overtones, three at a time, for [seconds]. */
    private fun tune(seed: Int, seconds: Int, sampleRate: Int = PRINT_SAMPLE_RATE): FloatArray {
        val random = Random(seed)
        val notes = List(3) { List(seconds * 4) { 220.0 * Math.pow(2.0, random.nextInt(36) / 12.0) to random.nextDouble(0.2, 1.0) } }
        return FloatArray(seconds * sampleRate) { index ->
            val time = index / sampleRate.toDouble()
            notes.sumOf { line ->
                val (pitch, loudness) = line[(time * 4).toInt()]
                loudness * (sin(2 * PI * pitch * time) + 0.5 * sin(4 * PI * pitch * time) + 0.25 * sin(6 * PI * pitch * time))
            }.toFloat() / 6
        }
    }

    private fun printOf(samples: FloatArray) = checkNotNull(soundPrintOf(samples))

    private fun matchOf(a: FloatArray, b: FloatArray) = matchPercentOf(printOf(a).differenceFrom(printOf(b)))

    @Test
    fun `one tune is the same quieter, noisier, or started later`() {
        val original = tune(seed = 1, seconds = 24)
        val random = Random(9)
        assertEquals(99, matchOf(original, original))
        assertTrue(matchOf(original, FloatArray(original.size) { original[it] * 0.3f + random.nextFloat() * 0.01f }) >= 95)
        val later = FloatArray(original.size) { if (it < 40_000) 0f else original[it - 40_000] }
        assertTrue(matchOf(original, later) >= 95)
    }

    @Test
    fun `another tune is not`() {
        val prints = (1..8).map { printOf(tune(it, seconds = 24)) }
        for (first in prints.indices) for (second in first + 1..prints.lastIndex) {
            assertTrue(matchPercentOf(prints[first].differenceFrom(prints[second])) < 30)
        }
    }

    @Test
    fun `any sample rate and number of channels is gathered as one`() {
        val printed = printOf(tune(seed = 3, seconds = 12))
        for (sampleRate in listOf(8_000, 16_000, 44_100, 48_000)) {
            val sound = tune(seed = 3, seconds = 12, sampleRate)
            val gatherer = SampleGatherer(sampleRate, channels = 2, limit = 12 * PRINT_SAMPLE_RATE)
            // Given as a decoder does, a buffer at a time.
            sound.toList().chunked(960).forEach { part -> part.flatMap { listOf(it, it) }.toFloatArray().let { gatherer.addAll(it, it.size) } }
            assertTrue("$sampleRate", matchPercentOf(printed.differenceFrom(printOf(gatherer.gathered()))) >= 95)
        }
    }

    @Test
    fun `silence has no print, and prints are kept as they are`() {
        assertNull(soundPrintOf(FloatArray(PRINT_SAMPLE_RATE * 10)))
        assertNull(soundPrintOf(FloatArray(100)))
        val prints = listOf(printOf(tune(1, 12)), printOf(tune(2, 5)))
        val read = soundsIn(prints.toBytes())
        assertEquals(2, read.size)
        prints.zip(read) { a, b -> assertArrayEquals(a.moments, b.moments) }
        assertEquals(emptyList<SoundPrint>(), soundsIn(ByteArray(0)))
    }

    /**
     * On real files, where SOUNDS names a folder of them decoded to 16-bit stereo at 44.1 kHz, as "name@copy.raw": those of one name
     * are one recording. Each is listened to as the app does.
     */
    @Test
    fun `real recordings are told apart`() {
        val folder = System.getenv("SOUNDS")
        assumeTrue(folder != null)
        val files = File(checkNotNull(folder)).listFiles().orEmpty().filter { it.extension == "raw" }.sorted()
        val started = System.nanoTime()
        val prints = files.associateWith { file ->
            val samples = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val frames = samples.remaining() / 2
            val places = if (frames < 60 * 44_100) listOf(0 to 40) else listOf((frames * 0.15).toInt() to 24, (frames * 0.6).toInt() to 24)
            places.mapNotNull { (start, seconds) ->
                val gatherer = SampleGatherer(44_100, channels = 2, limit = seconds * PRINT_SAMPLE_RATE)
                var at = start * 2
                while (!gatherer.isFull && at < samples.limit()) {
                    val part = FloatArray(minOf(2304, samples.limit() - at)) { samples.get(at++) / 32768f }
                    gatherer.addAll(part, part.size)
                }
                soundPrintOf(gatherer.gathered())
            }
        }
        val printed = System.nanoTime()
        val same = mutableListOf<Int>()
        val other = mutableListOf<Int>()
        for (i in files.indices) for (j in i + 1..files.lastIndex) {
            val percent = matchPercentOf(checkNotNull(differenceBetween(prints.getValue(files[i]), prints.getValue(files[j]))))
            (if (files[i].name.substringBefore('@') == files[j].name.substringBefore('@')) same else other) += percent
        }
        println("RESULT ${files.size} files; same ${same.size} pairs, least sure ${same.min()}%; other ${other.size} pairs, most alike ${other.max()}%")
        // Timed once warm, as a search of a whole library is.
        val compared = System.nanoTime()
        repeat(50) { files.forEach { a -> files.forEach { b -> if (a != b) prints.getValue(a).first().differenceFrom(prints.getValue(b).first()) } } }
        val pairNanos = (System.nanoTime() - compared) / (50 * files.size * (files.size - 1))
        println("RESULT print ${(printed - started) / 1_000_000 / files.size} ms a file, compare ${pairNanos / 1_000} us a pair")
        assertTrue(same.min() >= 95)
        assertTrue(other.max() < 50)
    }
}
