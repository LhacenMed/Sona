package com.lhacenmed.sona.feature.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How often a listen under way is written down, so a crash loses little of it. */
private const val SaveIntervalMs = 30_000L

/** A listen shorter than this that is no play is not worth keeping: a song skipped past. */
private const val MinListenMs = 1_000L

/** A seek back further than this, within one listen, is hearing a part again. */
private const val ReplayedBackMs = 5_000L

/**
 * How much of an item has to be played before the listen is a play: a video counts the moment it plays, as a view does; a
 * song once it is really heard, past a slip of the finger. A song skipped is still a play - how much of it was heard is what
 * taste learns from, see `Tastes`.
 */
internal fun countedAfterMs(isVideo: Boolean): Long = if (isVideo) 0L else MinListenMs

/**
 * Keeps the play records Recent, Your top and Listening stats are made of - Fossify's `PlayHistoryRecorder`, attached to
 * the service's own [player], so every listen is recorded however playback was started - the app, the
 * notification, a headset, another controller - and whether or not any screen is open. A Private Folder
 * item's listens count as a library track's do, written down in the folder instead - see [ListenHistory].
 *
 * Two things are recorded of each listen, one track playing through once:
 *
 *  - It is made recent the moment it actually starts playing - never merely by being put in the queue, as
 *    a queue restored at launch is.
 *  - It is written down as a listen, with the time it really played, as it goes - and is a play once [countedAfterMs]
 *    of it has been played, only once - unless it is played from a collection whose plays the user keeps out of Your top,
 *    see [PlaybackSettings.uncountedParents], which keeps it out of every number: the same track counts as ever played from
 *    anywhere else. What counts is what was actually played: seeking skips what it passes over, a pause stops the clock
 *    without starting it over.
 *
 * Each listen also says how much of the track was heard, whether the user asked for it and whether they skipped on from it: what
 * shuffle learns their taste from - see `Tastes`. No threshold has a say in that.
 *
 * A track playing again - repeated, or come round in the queue - is a new listen. The queue changing
 * around the track playing is not.
 *
 * Runs on the player's thread, the main one, as its listener callbacks do.
 */
internal class PlayHistoryRecorder(
    private val player: Player,
    private val scope: CoroutineScope,
    private val history: ListenHistory,
    private val playbackSettings: PlaybackSettings,
) : Player.Listener {

    /** The item of the listen under way, or null with nothing loaded. */
    private var item: MediaItem? = null

    /** When the listen began, by the clock - 0 until it does. */
    private var startedAt = 0L

    /** The real time played in the segments already over, and when the one playing now began - 0 while nothing plays. */
    private var playedRealMs = 0L
    private var realSegmentStart = 0L

    /** The time played in the segments already over - those a pause or a seek ended. */
    private var listenedMs = 0L

    /** Where the segment playing now began, or [C.TIME_UNSET] while nothing plays. */
    private var segmentStartMs = C.TIME_UNSET

    /** How long the item is, once known. */
    private var durationMs = 0L

    /** Whether the user asked for the item, or skipped on from it - what taste is learned from. */
    private var isChosen = false
    private var isSkipped = false

    /** Whether a part of the item was heard again - told once a listen. */
    private var isReplayed = false

    /** Whether the item being sought to is asked for, rather than merely the next one. */
    private var seeksChosen = false

    private var isCounted = false
    private var countJob: Job? = null
    private var saveJob: Job? = null

    fun attach() {
        player.addListener(this)
        startListen(player.currentMediaItem, isChosen = false)
        onIsPlayingChanged(player.isPlaying)
    }

    fun detach() {
        player.removeListener(this)
        startListen(null, isChosen = false)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        // A queue rebuilt or edited around the track playing leaves its listen as it was.
        val isSameTrack = mediaItem?.mediaId == item?.mediaId
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && isSameTrack) return
        startListen(
            mediaItem,
            isChosen = when (reason) {
                Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> true
                Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> seeksChosen
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> mediaItem?.isChosen == true
                else -> false
            },
        )
        if (player.isPlaying) startSegment()
        scheduleCount()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            startSegment()
        } else {
            endSegment(player.currentPosition)
            pauseRealTime()
            save()
        }
        scheduleCount()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val isSeek = reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
        // Another track, or this one round again, is a new listen - see onMediaItemTransition: this one ends here.
        val isLeft = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ||
            (isSeek && oldPosition.mediaItemIndex != newPosition.mediaItemIndex) ||
            oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId
        if (isLeft) {
            endSegment(oldPosition.positionMs)
            if (isSeek) {
                // On to the next is a skip; back, or to one picked from the queue, is asking for that one.
                val next = player.currentTimeline.getNextWindowIndex(oldPosition.mediaItemIndex, Player.REPEAT_MODE_ALL, player.shuffleModeEnabled)
                isSkipped = next == newPosition.mediaItemIndex
                seeksChosen = !isSkipped
            }
            return
        }
        if (!isSeek) return
        val listened = item
        if (!isReplayed && listened != null && newPosition.positionMs < oldPosition.positionMs - ReplayedBackMs && isKept(listened)) {
            isReplayed = true
            write { history.recordReplayed(listened) }
        }
        // What was played up to the seek counts; what the seek passed over does not.
        if (segmentStartMs == C.TIME_UNSET) return
        endSegment(oldPosition.positionMs)
        segmentStartMs = newPosition.positionMs
        scheduleCount()
    }

    // The speed decides how soon the rest is played; the length becomes known once the track is prepared.
    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = scheduleCount()

    override fun onTimelineChanged(timeline: Timeline, reason: Int) = scheduleCount()

    private fun startListen(mediaItem: MediaItem?, isChosen: Boolean) {
        pauseRealTime()
        // The player is on the new item by now: where it stands says nothing of the old one.
        if (player.currentMediaItem?.mediaId != item?.mediaId) segmentStartMs = C.TIME_UNSET
        save()
        countJob?.cancel()
        item = mediaItem
        startedAt = 0L
        playedRealMs = 0L
        listenedMs = 0L
        segmentStartMs = C.TIME_UNSET
        durationMs = 0L
        this.isChosen = isChosen
        isSkipped = false
        isReplayed = false
        isCounted = false
    }

    private fun startSegment() {
        val listened = item ?: return
        segmentStartMs = player.currentPosition
        if (realSegmentStart == 0L) realSegmentStart = SystemClock.elapsedRealtime()
        saveJob?.cancel()
        saveJob = scope.launch {
            while (true) {
                delay(SaveIntervalMs)
                save()
            }
        }
        if (startedAt != 0L) return
        startedAt = System.currentTimeMillis()
        if (playbackSettings.pausesListenHistory.value) return
        val playedAt = startedAt
        write { history.recordStarted(listened, playedAt) }
    }

    private fun pauseRealTime() {
        saveJob?.cancel()
        playedRealMs = realTimePlayed()
        realSegmentStart = 0L
    }

    private fun realTimePlayed(): Long =
        playedRealMs + if (realSegmentStart == 0L) 0L else SystemClock.elapsedRealtime() - realSegmentStart

    /** Writes the listen down as far as it has come - looked at as it is, so a collection no longer counted is followed at once. */
    private fun save() {
        val listened = item ?: return
        val realMs = realTimePlayed()
        if (startedAt == 0L || (realMs < MinListenMs && !isCounted) || !isKept(listened)) return
        val begunAt = startedAt
        val isPlay = isCounted
        val heardShare = if (durationMs > 0) (listened().toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val wasChosen = isChosen
        val wasSkipped = isSkipped
        write { history.recordListen(listened, begunAt, realMs, isPlay, heardShare, wasChosen, wasSkipped) }
    }

    private fun isKept(listened: MediaItem): Boolean =
        !playbackSettings.pausesListenHistory.value && listened.playbackParent !in playbackSettings.uncountedParents.value

    /** Not cancelled with [scope], so the last of a listen is written as its player goes. */
    private fun write(record: suspend () -> Unit) {
        scope.launch(NonCancellable + Dispatchers.IO) { record() }
    }

    private fun endSegment(atMs: Long) {
        if (segmentStartMs == C.TIME_UNSET) return
        listenedMs += (atMs - segmentStartMs).coerceAtLeast(0L)
        segmentStartMs = C.TIME_UNSET
    }

    /** The time played of this listen so far, the segment playing now included. */
    private fun listened(): Long =
        listenedMs + if (segmentStartMs == C.TIME_UNSET) 0L else (player.currentPosition - segmentStartMs).coerceAtLeast(0L)

    /**
     * Arms the count for when the rest of [countedAfterMs] will have been played at the current speed, or
     * disarms it while nothing plays. It looks again as it fires rather than trusting the arithmetic, so
     * nothing it missed can count a listen short of the mark.
     */
    private fun scheduleCount() {
        countJob?.cancel()
        val listened = item ?: return
        // As a queue is swapped the player is on the new item a moment before its listen starts.
        if (player.currentMediaItem?.mediaId != listened.mediaId) return
        player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.let { durationMs = it }
        if (isCounted || !player.isPlaying) return
        val thresholdMs = countedAfterMs(listened.isVideo)
        val remainingMs = thresholdMs - listened()
        if (remainingMs <= 0L) {
            count(listened)
            return
        }
        val speed = player.playbackParameters.speed.takeIf { it > 0f } ?: 1f
        countJob = scope.launch {
            delay((remainingMs / speed).toLong() + 1)
            scheduleCount()
        }
    }

    private fun count(listened: MediaItem) {
        isCounted = true
        save()
        if (isKept(listened)) write { history.recordPrivatePlay(listened) }
    }
}
