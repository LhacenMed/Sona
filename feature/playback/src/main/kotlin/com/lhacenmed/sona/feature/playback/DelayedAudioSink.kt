package com.lhacenmed.sona.feature.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/**
 * [sink], heard [delayMs] later than the picture - earlier while negative. The picture follows the time the sound says it
 * is at, so that time is what moves: the sound itself plays on untouched, whatever the delay changes to.
 */
@OptIn(UnstableApi::class)
internal class DelayedAudioSink(sink: AudioSink, private val delayMs: () -> Long) : ForwardingAudioSink(sink) {

    /** Where the sound began after the last seek: the picture waits there, rather than going back past it. */
    private var startUs: Long? = null

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (startUs == null) startUs = presentationTimeUs
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val soundUs = super.getCurrentPositionUs(sourceEnded)
        if (soundUs == AudioSink.CURRENT_POSITION_NOT_SET) return soundUs
        return pictureTimeUs(soundUs, startUs ?: soundUs, delayMs(), playbackParameters.speed)
    }

    override fun flush() {
        startUs = null
        super.flush()
    }

    override fun reset() {
        startUs = null
        super.reset()
    }
}

/** The time the picture is at while the sound is at [soundUs], begun at [startUs], [delayMs] after it in real time at [speed]. */
internal fun pictureTimeUs(soundUs: Long, startUs: Long, delayMs: Long, speed: Float): Long =
    (soundUs + (delayMs * 1_000 * speed).toLong()).coerceAtLeast(minOf(startUs, soundUs))
