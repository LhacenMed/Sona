package com.lhacenmed.sona.feature.playback

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.video.VideoRendererEventListener
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoRenderer

/**
 * Every format the device decodes itself, and FFmpeg behind it - dav1d for AV1 - for the rest: the audio it cannot decode, a
 * film's AC-3, DTS or TrueHD track, and every picture it would otherwise decode in its own software, many times slower, which
 * leaves a heavy video's frames behind its sound. A decoder that fails to start hands over to the next that can play it.
 *
 * With [soundDelayMs], the sound is heard that much after the picture - see [DelayedAudioSink].
 */
@OptIn(UnstableApi::class)
internal fun sonaRenderersFactory(context: Context, soundDelayMs: (() -> Long)? = null): DefaultRenderersFactory =
    SonaRenderersFactory(context, soundDelayMs)
        .setMediaCodecSelector(HardwarePictureCodecSelector)
        .setEnableDecoderFallback(true)

/** The device's decoders - but for a picture FFmpeg decodes, only those that decode it in hardware. */
@OptIn(UnstableApi::class)
private val HardwarePictureCodecSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
    val decoders = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
    if (MimeTypes.isVideo(mimeType) && FfmpegLibrary.supportsFormat(mimeType)) decoders.filterNot { it.softwareOnly } else decoders
}

/** Media3's renderers with FFmpeg's after them - leaving the subtitles to Media3's own, which the subtitles are read from. */
@OptIn(UnstableApi::class)
private class SonaRenderersFactory(context: Context, private val soundDelayMs: (() -> Long)?) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParameters: Boolean): AudioSink? {
        val sink = super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParameters)
        return if (sink != null && soundDelayMs != null) DelayedAudioSink(sink, soundDelayMs) else sink
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        super.buildVideoRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out,
        )
        out += FfmpegVideoRenderer(allowedVideoJoiningTimeMs, eventHandler, eventListener, MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY)
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
        out += FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
    }
}

/**
 * How a video's file is read - through [trackFiles], knowing which frames nothing depends on, so a seek decodes only those it
 * needs - and a video downloading, as it downloads, through [liveSources].
 */
@OptIn(UnstableApi::class)
internal fun videoMediaSourceFactory(context: Context, trackFiles: TrackFiles, liveSources: LiveDownloadSources): MediaSource.Factory {
    val dataSourceFactory = trackFiles.dataSourceFactory(liveSources.dataSourceFactory(DefaultDataSource.Factory(context)))
    val files = DefaultMediaSourceFactory(dataSourceFactory)
        .experimentalSetCodecsToParseWithinGopSampleDependencies(C.VIDEO_CODEC_FLAG_H264 or C.VIDEO_CODEC_FLAG_H265)
    return liveSources.mediaSourceFactory(files, dataSourceFactory)
}

/** The queue in the order it plays - shuffle order while shuffling - the way ArchiveTune's `getQueueWindows` walks it. */
internal fun Player.queueEntries(): List<QueueEntry> {
    val timeline = currentTimeline
    if (timeline.isEmpty) return emptyList()
    val window = Timeline.Window()
    val occurrences = HashMap<Long, Int>()
    val queue = ArrayList<QueueEntry>(timeline.windowCount)
    var mediaItemIndex = timeline.getFirstWindowIndex(shuffleModeEnabled)
    while (mediaItemIndex != C.INDEX_UNSET) {
        timeline.getWindow(mediaItemIndex, window).mediaItem.idInSpace?.let { trackId ->
            val occurrence = occurrences.merge(trackId, 1, Int::plus)
            queue += QueueEntry(key = "$trackId:$occurrence", mediaItemIndex = mediaItemIndex, trackId = trackId)
        }
        mediaItemIndex = timeline.getNextWindowIndex(mediaItemIndex, Player.REPEAT_MODE_OFF, shuffleModeEnabled)
    }
    return queue
}

/** The queue's indices in the order it plays - the shuffle order while shuffling. */
internal fun Player.playOrder(): MutableList<Int> {
    val timeline = currentTimeline
    val order = ArrayList<Int>(timeline.windowCount)
    var index = timeline.getFirstWindowIndex(shuffleModeEnabled)
    while (index != C.INDEX_UNSET) {
        order += index
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffleModeEnabled)
    }
    return order
}

/**
 * Puts [item] back exactly where it was taken from: at [mediaItemIndex] in the player's own order and, shuffled, at
 * [playPosition] in the order the queue plays - where adding it alone would file it beside whichever item now follows its
 * index. [deal] is how the player's queue is shuffled - see [QueueShuffleOrder].
 *
 * Shuffled, the order is armed with that place before the item is added, so the queue changes once, with the item
 * already where it belongs - arming it changes nothing that plays.
 */
internal fun ExoPlayer.restoreQueueItem(item: MediaItem, mediaItemIndex: Int, playPosition: Int, deal: (count: Int) -> List<Int>) {
    if (shuffleModeEnabled) setShuffleOrder(QueueShuffleOrder.insertingAt(playOrder().toIntArray(), playPosition, deal))
    addMediaItem(mediaItemIndex.coerceIn(0, mediaItemCount), item)
}

/** The files this player holds a track of: the one playing, and the next, which it opens ahead of time - the only ones it reads. */
internal fun Player.heldFileUris(): Set<String> {
    // The current item by itself, not by its index: an empty queue still reports index 0, with nothing there.
    val next = nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let(::getMediaItemAt)
    return listOfNotNull(currentMediaItem, next).mapNotNullTo(HashSet()) { it.localConfiguration?.uri?.toString() }
}

/**
 * Adds [items] to the queue, right after the one playing with [playNext] and at its end otherwise, in the order given. One
 * already queued moves there rather than playing twice; the one playing stays where it is. For a player whose shuffle order is a
 * [QueueShuffleOrder], which has what is added play where it was put.
 */
internal fun Player.enqueue(items: List<MediaItem>, playNext: Boolean) {
    val currentMediaId = currentMediaItem?.mediaId
    val added = items.distinctBy { it.mediaId }.filter { it.mediaId != currentMediaId }
    if (added.isEmpty()) return

    val movingMediaIds = added.mapTo(HashSet()) { it.mediaId }
    fun isMoving(index: Int) = index != currentMediaItemIndex && getMediaItemAt(index).mediaId in movingMediaIds
    // Last to first, in runs, so each removal leaves the indices still to visit untouched.
    var index = mediaItemCount - 1
    while (index >= 0) {
        if (!isMoving(index)) {
            index--
            continue
        }
        val runEndExclusive = index + 1
        while (index >= 0 && isMoving(index)) index--
        removeMediaItems(index + 1, runEndExclusive)
    }

    val nextIndex = if (playNext) currentTimeline.getNextWindowIndex(currentMediaItemIndex, Player.REPEAT_MODE_OFF, shuffleModeEnabled) else C.INDEX_UNSET
    addMediaItems(nextIndex.takeUnless { it == C.INDEX_UNSET } ?: mediaItemCount, added)
}
