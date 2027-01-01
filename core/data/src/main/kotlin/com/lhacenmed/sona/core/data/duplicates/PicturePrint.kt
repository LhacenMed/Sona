package com.lhacenmed.sona.core.data.duplicates

import java.nio.ByteBuffer

internal const val FRAME_BITS_WIDTH = 9
internal const val FRAME_BITS_HEIGHT = 8

/** A frame with nothing to see - black, or one colour - which says nothing of its video. */
internal const val BLANK_FRAME = 0L

/** How much lighter one place must be than the next to be told from it. */
private const val LEAST_CONTRAST = 3

/** What a video looks like at a few places: for each, 64 bits saying where its picture gets lighter from left to right. */
internal class PicturePrint(val frames: LongArray) {

    /** The share of bits this and [other] differ by, in the middle one of their frames - null where there is nothing to compare. */
    fun differenceFrom(other: PicturePrint): Float? {
        val differences = frames.zip(other.frames) { a, b -> if (a == BLANK_FRAME || b == BLANK_FRAME) null else (a xor b).countOneBits() / Long.SIZE_BITS.toFloat() }
            .filterNotNull().sorted()
        return differences.getOrNull(differences.size / 2)
    }

    fun toBytes(): ByteArray = ByteBuffer.allocate(frames.size * Long.SIZE_BYTES).apply { frames.forEach(::putLong) }.array()

    companion object {
        fun of(bytes: ByteArray): PicturePrint = PicturePrint(ByteBuffer.wrap(bytes).asLongBuffer().let { buffer -> LongArray(buffer.remaining()).also(buffer::get) })
    }
}

/** The bits of a frame [FRAME_BITS_WIDTH] by [FRAME_BITS_HEIGHT], its [pixels] in rows. */
internal fun frameBitsOf(pixels: IntArray): Long {
    val light = pixels.map { (it shr 16 and 0xFF) * 3 + (it shr 8 and 0xFF) * 6 + (it and 0xFF) }
    var bits = 0L
    repeat(FRAME_BITS_HEIGHT) { row ->
        repeat(FRAME_BITS_WIDTH - 1) { column ->
            val at = row * FRAME_BITS_WIDTH + column
            if (light[at] - light[at + 1] > LEAST_CONTRAST) bits = bits or (1L shl row * (FRAME_BITS_WIDTH - 1) + column)
        }
    }
    return bits
}
