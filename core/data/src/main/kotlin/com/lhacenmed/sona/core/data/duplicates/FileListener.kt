package com.lhacenmed.sona.core.data.duplicates

import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.graphics.scale
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val WAIT_US = 10_000L

/** How many empty turns a decoder is given before it is taken for stuck: some five seconds. */
private const val MAX_IDLE_TURNS = 500

/** More than any decoder takes at once. */
private const val FIRST_BUFFERS = 64

/** Where in a file it is listened to, as shares of it, and for how long: twice, so two songs on one beat are told apart. */
private val ListenedAt = listOf(0.15, 0.6)
private const val LISTENED_SECONDS = 24

/** A file too short for both is listened to once, from its start. */
private const val SHORT_FILE_MS = 60_000L
private const val SHORT_FILE_SECONDS = 40

/** Where in a video it is looked at, as shares of it. */
private val LookedAt = listOf(0.15, 0.35, 0.55, 0.75, 0.9)

/** A part of a file to listen to. */
internal class ListenedPart(val startUs: Long, val seconds: Int)

/** The parts a file [durationMs] long is listened to in. */
internal fun partsOf(durationMs: Long): List<ListenedPart> =
    if (durationMs < SHORT_FILE_MS) listOf(ListenedPart(0, SHORT_FILE_SECONDS)) else ListenedAt.map { ListenedPart((durationMs * 1000 * it).toLong(), LISTENED_SECONDS) }

/**
 * What the file at [path] sounds like in each of [parts] - none where there is no sound, null where Android cannot read it, or it is
 * no longer [isWanted].
 */
internal fun listenTo(path: String, parts: List<ListenedPart>, isWanted: () -> Boolean): List<SoundPrint>? {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    return try {
        extractor.setDataSource(path)
        val track = (0..<extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            ?: return emptyList()
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val decoder = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
        codec = decoder
        decoder.configure(format, null, null, 0)
        decoder.start()
        parts.mapIndexed { index, part ->
            if (index > 0) decoder.flush()
            extractor.seekTo(part.startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            soundPrintOf(decoder.decode(extractor, part.seconds * PRINT_SAMPLE_RATE, isWanted) ?: return null) ?: return emptyList()
        }
    } catch (_: Exception) {
        // A damaged file, a format this phone does not decode, or one gone meanwhile: nothing is known of its sound.
        null
    } finally {
        codec?.release()
        extractor.release()
    }
}

/** The next [limit] samples [extractor] has, decoded - fewer where it ends first, null where the decoder is stuck or it is not [isWanted]. */
private fun MediaCodec.decode(extractor: MediaExtractor, limit: Int, isWanted: () -> Boolean): FloatArray? {
    val info = MediaCodec.BufferInfo()
    val reader = SoundReader()
    var gatherer: SampleGatherer? = null
    var isFloat = false
    var isInputOver = false
    var idleTurns = 0
    var room = FIRST_BUFFERS
    while (gatherer?.isFull != true) {
        if (idleTurns == MAX_IDLE_TURNS || !isWanted()) return null
        // As much as it takes at first, then a buffer for each it gives back: it always has something to do, and is never asked in
        // vain - each question is a wait for it, and there are thousands to a file.
        while (!isInputOver && room > 0) {
            val index = dequeueInputBuffer(0)
            if (index < 0) break
            room--
            val size = extractor.readSampleData(checkNotNull(getInputBuffer(index)), 0)
            isInputOver = size < 0
            queueInputBuffer(index, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0), if (isInputOver) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            extractor.advance()
        }
        val index = dequeueOutputBuffer(info, WAIT_US)
        if (index < 0) {
            idleTurns++
            room = FIRST_BUFFERS
            continue
        }
        idleTurns = 0
        room++
        // Asked once there is sound: some decoders only then say how they give it.
        val gathering = gatherer ?: outputFormat.let { output ->
            isFloat = output.containsKey(MediaFormat.KEY_PCM_ENCODING) && output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            SampleGatherer(output.getInteger(MediaFormat.KEY_SAMPLE_RATE), output.getInteger(MediaFormat.KEY_CHANNEL_COUNT), limit)
        }.also { gatherer = it }
        checkNotNull(getOutputBuffer(index)).order(ByteOrder.nativeOrder()).let { buffer ->
            buffer.position(info.offset).limit(info.offset + info.size)
            reader.read(buffer, isFloat, into = gathering)
        }
        releaseOutputBuffer(index, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
    }
    return gatherer?.gathered() ?: FloatArray(0)
}

/** The sound one of a decoder's buffers holds, read all at once: one by one, reading it would cost more than decoding it. */
private class SoundReader {
    private var shorts = ShortArray(0)
    private var floats = FloatArray(0)

    fun read(buffer: ByteBuffer, isFloat: Boolean, into: SampleGatherer) {
        val count = buffer.remaining() / if (isFloat) Float.SIZE_BYTES else Short.SIZE_BYTES
        if (floats.size < count) floats = FloatArray(count)
        if (isFloat) {
            buffer.asFloatBuffer().get(floats, 0, count)
        } else {
            if (shorts.size < count) shorts = ShortArray(count)
            buffer.asShortBuffer().get(shorts, 0, count)
            for (index in 0..<count) floats[index] = shorts[index] / Short.MAX_VALUE.toFloat()
        }
        into.addAll(floats, count)
    }
}

/** What the video at [path] looks like, [durationMs] long, at each place it is looked at - none for one with no picture Android can read, or no longer [isWanted]. */
internal fun lookAt(path: String, durationMs: Long, isWanted: () -> Boolean): PicturePrint {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        PicturePrint(LookedAt.map { place -> (if (isWanted()) retriever.frameAt((durationMs * 1000 * place).toLong()) else null)?.let(::frameBitsOf) ?: BLANK_FRAME }.toLongArray())
    } catch (_: Exception) {
        PicturePrint(LongArray(0))
    } finally {
        retriever.release()
    }
}

private fun MediaMetadataRetriever.frameAt(timeUs: Long): Bitmap? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, FRAME_LOOK_SIDE, FRAME_LOOK_SIDE)
    } else {
        getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
    }

private const val FRAME_LOOK_SIDE = 64

private fun frameBitsOf(frame: Bitmap): Long {
    // Squeezed to one shape whatever its own, so the same picture at another size is the same.
    val small = frame.scale(FRAME_BITS_WIDTH, FRAME_BITS_HEIGHT)
    val pixels = IntArray(FRAME_BITS_WIDTH * FRAME_BITS_HEIGHT)
    (if (small.config == Bitmap.Config.HARDWARE) small.copy(Bitmap.Config.ARGB_8888, false) else small)
        .getPixels(pixels, 0, FRAME_BITS_WIDTH, 0, 0, FRAME_BITS_WIDTH, FRAME_BITS_HEIGHT)
    return frameBitsOf(pixels)
}
