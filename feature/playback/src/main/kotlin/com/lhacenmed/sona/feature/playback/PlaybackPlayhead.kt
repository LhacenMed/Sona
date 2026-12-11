package com.lhacenmed.sona.feature.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Where the song is heard at one instant, and how it moves from there: all read together from the player itself.
 *
 * [jumps] counts the times it went somewhere rather than playing on - a seek, the next song, a repeat - so whoever
 * follows it can tell a jump, to be gone to at once, from the player's ordinary small corrections.
 */
data class Playhead(
    /** The song it is in, as [PlaybackUiState.currentTrackId] names it. */
    val trackId: Long?,
    val positionMs: Long,
    /** Whether it is moving now: sound coming out, not merely asked for - not while it buffers or before it starts. */
    val isAdvancing: Boolean,
    val speed: Float,
    /** 0 while not known. */
    val durationMs: Long,
    val jumps: Int,
)

/**
 * The service's own player, read directly: in this process, on the main thread it runs on, its position is the sound's
 * own clock as of this instant and its state is what it is doing now. A [androidx.media3.session.MediaController] only
 * estimates both between the session's reports, and corrects itself as each arrives - corrections every follower then
 * shows as stutters. Read only on the main thread.
 */
@Singleton
class PlaybackPlayhead @Inject constructor() {
    private var player: Player? = null
    private var jumps = 0

    private val listener =
        object : Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                jumps++
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                jumps++
            }
        }

    internal fun attach(player: Player) {
        detach()
        this.player = player
        player.addListener(listener)
    }

    internal fun detach() {
        player?.removeListener(listener)
        player = null
    }

    /** Where the player is now - null while the service is not running, when nothing plays. */
    fun read(): Playhead? =
        player?.let { player ->
            Playhead(
                trackId = player.currentMediaItem?.idInSpace,
                positionMs = player.currentPosition,
                isAdvancing = player.isPlaying,
                speed = player.playbackParameters.speed,
                durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L,
                jumps = jumps,
            )
        }
}
