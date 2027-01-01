package com.lhacenmed.sona.feature.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TICK_MS = 50L

/**
 * Fades each song into the next as it ends by itself, over [fadeMs] - none while that is 0.
 *
 * ArchiveTune swaps a second player into the session for this; here the session's [player] stays the one player everything
 * follows - the history, the resume positions, the equalizer, the notification. A short-lived helper from [newHelper] plays
 * the next song's opening while [player] fades out; once [player] has moved on to that song by itself, it is moved to where
 * the helper got to, and takes over from it. Pausing, seeking or skipping during a fade calls it off.
 *
 * [onFade] is how loud [player] plays against its level, 1 outside a fade; [levelOf] the level of a song from its tracks - see
 * [levelledVolume]. [canFade] says whether the song now playing may fade into the next at all: not while it repeats, nor where
 * playback is to stop at its end.
 */
@OptIn(UnstableApi::class)
internal class Crossfade(
    private val scope: CoroutineScope,
    private val player: ExoPlayer,
    private val newHelper: () -> ExoPlayer,
    private val fadeMs: () -> Long,
    private val canFade: () -> Boolean,
    private val levelOf: (Tracks) -> Float,
    private val onFade: (Float) -> Unit,
) {
    private class Fade(val helper: ExoPlayer, val toIndex: Int, val startMs: Long, val lengthMs: Long) {
        var helperLevel = 1f

        /** Whether [player] has reached the song the helper plays, and is catching up with it. */
        var isHandingOver = false
    }

    private var fade: Fade? = null
    private var ticking: Job? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val current = fade ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && player.currentMediaItemIndex == current.toIndex) {
                // Silent until it is where the helper is - seeking a file on the device takes a moment, the helper plays on.
                current.isHandingOver = true
                onFade(0f)
                current.helper.volume = current.helperLevel
                player.seekTo(current.helper.currentPosition)
            } else {
                cancel()
            }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            // The fade's own seek, as it hands over, is the only one it lets pass.
            if (reason == Player.DISCONTINUITY_REASON_SEEK && fade?.isHandingOver != true) cancel()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) follow() else stop()
        }
    }

    fun attach() {
        player.addListener(listener)
        if (player.playWhenReady) follow()
    }

    fun detach() {
        player.removeListener(listener)
        stop()
    }

    /** Looks where the song is as it plays, and only then: paused, the app is not woken for it. */
    private fun follow() {
        ticking?.cancel()
        ticking = scope.launch {
            while (isActive) {
                tick()
                delay(TICK_MS.milliseconds)
            }
        }
    }

    private fun stop() {
        ticking?.cancel()
        cancel()
    }

    private fun tick() {
        val current = fade
        if (current == null) {
            startIfDue()
            return
        }
        if (current.isHandingOver) {
            if (player.playbackState == Player.STATE_READY && player.isPlaying) finish(current)
            return
        }
        val progress = ((SystemClock.elapsedRealtime() - current.startMs).toFloat() / current.lengthMs).coerceIn(0f, 1f)
        onFade(cos(progress * PI / 2).toFloat())
        current.helper.volume = current.helperLevel * sin(progress * PI / 2).toFloat()
    }

    private fun startIfDue() {
        val lengthMs = fadeMs()
        if (lengthMs <= 0 || !player.isPlaying || !player.hasNextMediaItem() || !canFade()) return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration < lengthMs * 2) return
        val remaining = duration - player.currentPosition
        if (remaining !in 1..lengthMs) return

        val toIndex = player.nextMediaItemIndex
        val helper = newHelper()
        val started = Fade(helper, toIndex, SystemClock.elapsedRealtime(), remaining)
        helper.addListener(
            object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    started.helperLevel = levelOf(tracks)
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (fade === started) cancel()
                }
            },
        )
        helper.volume = 0f
        helper.setMediaItem(player.getMediaItemAt(toIndex))
        helper.playbackParameters = player.playbackParameters
        helper.prepare()
        helper.play()
        fade = started
    }

    private fun finish(current: Fade) {
        fade = null
        current.helper.release()
        onFade(1f)
    }

    /** Calls a fade off: the helper gone, [player] as loud as ever. */
    private fun cancel() {
        val current = fade ?: return
        fade = null
        current.helper.release()
        onFade(1f)
    }
}
