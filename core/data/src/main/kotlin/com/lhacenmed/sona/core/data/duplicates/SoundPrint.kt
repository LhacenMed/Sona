package com.lhacenmed.sona.core.data.duplicates

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The samples a second a file is listened to at: enough for all a print is made of. */
internal const val PRINT_SAMPLE_RATE = 11_025

private const val FRAME = 4096
private const val HOP = 512
private const val BANDS = 33
private const val LOWEST_HZ = 300.0
private const val HIGHEST_HZ = 3000.0

/** How much quieter than the loudest a moment is to count as silence, which is like any other. */
private const val SILENCE_RATIO = 1e-5

/** The print of a silent moment: compared with nothing. */
private const val SILENT = 0

/** How many moments - 46 ms each - two files may be apart: what one has before the other starts. */
private const val MAX_SHIFT = 330

/** The fewest moments compared, some 8 seconds: fewer could be alike by chance. */
private const val MIN_COMPARED = 170

/**
 * What a part of a file sounds like: for each moment, 32 bits saying between which of 33 bands its energy rose or fell since the
 * moment before - Haitsma and Kalker's audio fingerprint. The same recording keeps nearly all of them whatever format, quality
 * or loudness it is kept in, while another - the same singer, the same song sung again - has half of them another way, as chance
 * would. Measured on songs and on one reciter's recitations: at most 12% apart for the same, at least 43% for others.
 */
internal class SoundPrint(val moments: IntArray) {

    /** The share of bits this and [other] differ by where they lie best on each other - 1 where too little of them can be compared. */
    fun differenceFrom(other: SoundPrint): Float {
        val a = moments
        val b = other.moments
        val needed = min(MIN_COMPARED, (min(a.size, b.size) * 0.8).toInt()).coerceAtLeast(1)
        var best = 1f
        // A glance at a moment here and there, then a look at one in eight, and only at one place in two: the same lies nearly as well
        // a moment off, and elsewhere about half differs, which is passed over.
        for (shift in -MAX_SHIFT..MAX_SHIFT step 2) {
            if (differenceAt(a, b, shift, needed, step = 32, limit = GLANCE_LIMIT) > GLANCE_LIMIT) continue
            if (differenceAt(a, b, shift, needed, step = 8, limit = FIRST_LOOK_LIMIT) > FIRST_LOOK_LIMIT) continue
            for (near in shift - 1..shift + 1) best = min(best, differenceAt(a, b, near, needed, step = 1, limit = best))
        }
        return best
    }

    fun toBytes(): ByteArray = ByteBuffer.allocate(moments.size * Int.SIZE_BYTES).apply { moments.forEach(::putInt) }.array()

    companion object {
        private const val GLANCE_LIMIT = 0.46f
        private const val FIRST_LOOK_LIMIT = 0.38f

        fun of(bytes: ByteArray): SoundPrint = SoundPrint(ByteBuffer.wrap(bytes).asIntBuffer().let { buffer -> IntArray(buffer.remaining()).also(buffer::get) })

        /** How much [a] and [b] differ with [b] laid [shift] moments after where [a] starts - 1 where fewer than [needed] lie on each other, or it is over [limit]. */
        private fun differenceAt(a: IntArray, b: IntArray, shift: Int, needed: Int, step: Int, limit: Float): Float {
            val startA = max(0, shift)
            val startB = max(0, -shift)
            val length = min(a.size - startA, b.size - startB)
            if (length < needed) return 1f
            // Past this many, the rest cannot bring it back under the limit.
            val most = limit * (length / step + 1) * Int.SIZE_BITS
            var different = 0
            var compared = 0
            var index = 0
            while (index < length) {
                val first = a[startA + index]
                val second = b[startB + index]
                if (first != SILENT && second != SILENT) {
                    different += (first xor second).countOneBits()
                    compared++
                    if (different > most) return 1f
                }
                index += step
            }
            // How much of it is silence is only told by all of it.
            return if (compared == 0 || step == 1 && compared < length / 2) 1f else different / (compared * Int.SIZE_BITS.toFloat())
        }
    }
}

/** How sure it is that two files [difference] apart are one recording, in percent - never whole, which only the same bytes are. */
internal fun matchPercentOf(difference: Float): Int = (100 / (1 + exp((difference - 0.28) / 0.035))).roundToInt().coerceAtMost(99)

/** The print of [samples], at [PRINT_SAMPLE_RATE] - null for too few of them, or nothing but silence. */
internal fun soundPrintOf(samples: FloatArray): SoundPrint? {
    val count = (samples.size - FRAME) / HOP
    if (count < 2) return null
    val fourier = Fourier(FRAME)
    val edges = IntArray(BANDS + 1) { band ->
        (LOWEST_HZ * (HIGHEST_HZ / LOWEST_HZ).pow(band / BANDS.toDouble()) * FRAME / PRINT_SAMPLE_RATE).roundToInt()
    }
    val energies = Array(count) { DoubleArray(BANDS) }
    for (frame in 0..<count step 2) {
        val next = min(frame + 1, count - 1)
        fourier.addPowers(samples, frame * HOP, next * HOP, edges, energies[frame], energies[next])
    }
    val loudest = energies.maxOf { it.sum() }
    if (loudest <= 0.0) return null
    return SoundPrint(
        IntArray(count - 1) { index ->
            val before = energies[index]
            val now = energies[index + 1]
            if (now.sum() < loudest * SILENCE_RATIO) return@IntArray SILENT
            var bits = 0
            for (band in 0..<BANDS - 1) {
                if ((now[band] - now[band + 1]) - (before[band] - before[band + 1]) > 0) bits = bits or (1 shl band)
            }
            // A real moment is never taken for a silent one.
            if (bits == SILENT) 1 else bits
        },
    )
}

/** The Fourier transform of [size] samples, a power of four, windowed so each frame fades in and out. */
private class Fourier(private val size: Int) {
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / (size - 1)) }
    private val places = IntArray(size) { Integer.reverse(it) ushr (Int.SIZE_BITS - Integer.numberOfTrailingZeros(size)) }
    private val cosines = DoubleArray(size / 2) { cos(2 * PI * it / size) }
    private val sines = DoubleArray(size / 2) { sin(2 * PI * it / size) }
    private val real = DoubleArray(size)
    private val imaginary = DoubleArray(size)

    /**
     * Adds to each of [bands] the power the [size] samples of [samples] from [start] have between its two of [edges], and to
     * [nextBands] that of those from [nextStart] - unless they are the same: two at once cost what one would, a transform having room
     * for both.
     */
    fun addPowers(samples: FloatArray, start: Int, nextStart: Int, edges: IntArray, bands: DoubleArray, nextBands: DoubleArray) {
        transform(samples, start, nextStart)
        val real = real
        val imaginary = imaginary
        for (band in bands.indices) {
            var power = 0.0
            var nextPower = 0.0
            for (frequency in edges[band]..<edges[band + 1]) {
                val mirrored = size - frequency
                val firstReal = real[frequency] + real[mirrored]
                val firstImaginary = imaginary[frequency] - imaginary[mirrored]
                val nextReal = imaginary[frequency] + imaginary[mirrored]
                val nextImaginary = real[mirrored] - real[frequency]
                power += firstReal * firstReal + firstImaginary * firstImaginary
                nextPower += nextReal * nextReal + nextImaginary * nextImaginary
            }
            bands[band] += power
            if (nextStart != start) nextBands[band] += nextPower
        }
    }

    /**
     * The transform itself, two of its steps at a time. Written for a phone: this is most of what listening to a file costs, run tens
     * of millions of times for each, and Android reads a local far sooner than a field.
     */
    private fun transform(samples: FloatArray, start: Int, nextStart: Int) {
        val size = size
        val real = real
        val imaginary = imaginary
        val cosines = cosines
        val sines = sines
        val window = window
        val places = places
        for (index in 0..<size) {
            val place = places[index]
            val weight = window[index]
            real[place] = samples[start + index] * weight
            imaginary[place] = samples[nextStart + index] * weight
        }
        var quarter = 1
        while (quarter < size) {
            val stride = size / (quarter * 4)
            for (offset in 0..<quarter) {
                val cosine = cosines[offset * stride]
                val sine = sines[offset * stride]
                val doubleCosine = cosines[offset * stride * 2]
                val doubleSine = sines[offset * stride * 2]
                var first = offset
                while (first < size) {
                    val second = first + quarter
                    val third = second + quarter
                    val fourth = third + quarter
                    val secondReal = real[second] * doubleCosine + imaginary[second] * doubleSine
                    val secondImaginary = imaginary[second] * doubleCosine - real[second] * doubleSine
                    val fourthReal = real[fourth] * doubleCosine + imaginary[fourth] * doubleSine
                    val fourthImaginary = imaginary[fourth] * doubleCosine - real[fourth] * doubleSine
                    val sumReal = real[first] + secondReal
                    val sumImaginary = imaginary[first] + secondImaginary
                    val lessReal = real[first] - secondReal
                    val lessImaginary = imaginary[first] - secondImaginary
                    val laterSumReal = real[third] + fourthReal
                    val laterSumImaginary = imaginary[third] + fourthImaginary
                    val laterLessReal = real[third] - fourthReal
                    val laterLessImaginary = imaginary[third] - fourthImaginary
                    val turnedSumReal = laterSumReal * cosine + laterSumImaginary * sine
                    val turnedSumImaginary = laterSumImaginary * cosine - laterSumReal * sine
                    // A quarter turn further.
                    val turnedLessReal = laterLessImaginary * cosine - laterLessReal * sine
                    val turnedLessImaginary = -(laterLessReal * cosine + laterLessImaginary * sine)
                    real[first] = sumReal + turnedSumReal
                    imaginary[first] = sumImaginary + turnedSumImaginary
                    real[third] = sumReal - turnedSumReal
                    imaginary[third] = sumImaginary - turnedSumImaginary
                    real[second] = lessReal + turnedLessReal
                    imaginary[second] = lessImaginary + turnedLessImaginary
                    real[fourth] = lessReal - turnedLessReal
                    imaginary[fourth] = lessImaginary - turnedLessImaginary
                    first += quarter * 4
                }
            }
            quarter *= 4
        }
    }
}
