package com.lhacenmed.sona.core.data.duplicates

import kotlin.math.ceil
import kotlin.math.min

/**
 * Gathers a file's sound as it is decoded into one channel at [PRINT_SAMPLE_RATE], up to [limit] samples: each is the mean of what
 * it covers, taken twice over, so the high notes it has no room for do not come back as low ones.
 */
internal class SampleGatherer(sampleRate: Int, private val channels: Int, private val limit: Int) {
    private val step = sampleRate / PRINT_SAMPLE_RATE.toDouble()
    private val samples = FloatArray(limit)

    /** How much each of the samples a mean is taken of counts, the middle ones most. */
    private val weights = (step * 2).toInt().coerceAtLeast(1).let { count -> FloatArray(count) { 1f + min(it, count - 1 - it) } }
    private val totalWeight = weights.sum()

    /** What was given last, in one channel, after as much of what came before as a mean reaches back to. */
    private var recent = FloatArray(weights.size)
    private var size = 0
    private var read = 0L

    val isFull: Boolean get() = size == limit

    /** Takes the next [count] of [sound], the channels one after another. */
    fun addAll(sound: FloatArray, count: Int) {
        val frames = count / channels
        val before = weights.size - 1
        if (recent.size < before + frames) recent = recent.copyOf(before + frames)
        val recent = recent
        val channels = channels
        var at = 0
        for (frame in 0..<frames) {
            var sum = 0f
            for (channel in 0..<channels) sum += sound[at++]
            recent[before + frame] = sum / channels
        }
        val weights = weights
        while (size < limit) {
            val due = ceil((size + 1) * step).toLong()
            if (due > read + frames) break
            val start = (due - read).toInt() - 1
            var sum = 0f
            for (index in weights.indices) sum += recent[start + index] * weights[index]
            samples[size++] = sum / totalWeight
        }
        recent.copyInto(recent, 0, frames, frames + before)
        read += frames
    }

    fun gathered(): FloatArray = samples.copyOf(size)
}
