package com.lhacenmed.sona.feature.video.controls

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.lerp
import com.lhacenmed.sona.core.designsystem.component.rememberFollowingSliderState
import com.lhacenmed.sona.core.designsystem.player.PlayerElapsedTime
import com.lhacenmed.sona.core.designsystem.player.PlayerEndTime
import com.lhacenmed.sona.core.designsystem.player.PlayerTimes
import com.lhacenmed.sona.core.designsystem.player.playbackTimeWidth
import com.lhacenmed.sona.core.model.VideoChapter
import com.lhacenmed.sona.core.model.indexAt
import com.lhacenmed.sona.feature.video.VideoPlayerTokens
import com.lhacenmed.sona.feature.video.scrub.VideoScrubState
import kotlin.math.abs
import com.lhacenmed.sona.core.designsystem.component.LeftToRight

/**
 * Material's slider, for its dragging, touch target and accessibility, drawn as the player's design draws it: a line cut at
 * each of the video's [chapters], and an upright thumb the line is cleared around. The line is filled as far as the video has
 * played; under a scrub the thumb swells and moves alone - the video playing on where it was, the line filled to the thumb in
 * white - every chapter thickens, the one the thumb is over the most, and the video's Most replayed graph - its
 * [replayHeights] - rises over the line, where it has one. Brought back to where the video is, the thumb snaps to it and
 * shrinks back, following the video, until pulled away or moved on after a rest - see [VideoScrubState.dragTo]. Each of the
 * video's [bookmarksMs] is a dot along the line, which holds the thumb the same way - letting go there goes to it.
 *
 * Everything that moves is read as it is drawn, so a scrub draws this again and composes nothing beyond the slider's own value.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoSeekBar(
    position: VideoPosition,
    durationMs: Long,
    scrub: VideoScrubState,
    replayHeights: FloatArray?,
    chapters: List<VideoChapter>,
    bookmarksMs: List<Long>,
    downloadedFraction: Float?,
    modifier: Modifier = Modifier,
) {
    // From the start of the video on the left to its end on the right, in every language.
    LeftToRight {
        val shownMs = scrub.shownPositionMs(position.positionMs)
        val chapterStarts = remember(chapters, durationMs) { chapterStartsOf(chapters, durationMs) }
        val interactionSource = remember { MutableInteractionSource() }
        val density = LocalDensity.current
        val scrubProgress = animateFloatAsState(
            targetValue = if (scrub.isActive) 1f else 0f,
            animationSpec = tween(VideoPlayerTokens.SEEK_MOTION_MS),
            label = "scrubProgress",
        )
        val snapProgress = animateFloatAsState(
            targetValue = if (scrub.isSnapped) 1f else 0f,
            animationSpec = tween(VideoPlayerTokens.SEEK_MOTION_MS),
            label = "snapProgress",
        )
        val heatmapReveal = animateFloatAsState(
            targetValue = if (scrub.isActive && replayHeights != null) 1f else 0f,
            animationSpec = tween(VideoPlayerTokens.HEATMAP_REVEAL_MS, easing = FastOutSlowInEasing),
            label = "heatmapReveal",
        )
        Slider(
            state = rememberFollowingSliderState(fractionOf(shownMs, durationMs)),
            onValueChange = { fraction ->
                scrub.begin(position.positionMs)
                // The radii are the finger's, so they are worth more of a longer video.
                val msPerPx = durationMs / scrub.trackBounds.width.coerceAtLeast(1f)
                scrub.dragTo(
                    positionMs = (fraction * durationMs).toLong(),
                    playingMs = position.positionMs,
                    snapRadiusMs = (with(density) { VideoPlayerTokens.ScrubSnapRadius.toPx() } * msPerPx).toLong(),
                    releaseRadiusMs = (with(density) { VideoPlayerTokens.ScrubSnapReleaseRadius.toPx() } * msPerPx).toLong(),
                    bookmarksMs = bookmarksMs,
                )
            },
            onValueChangeFinished = scrub::end,
            enabled = durationMs > 0L,
            interactionSource = interactionSource,
            thumb = {
                val accent = VideoPlayerTokens.Accent
                Canvas(Modifier.size(VideoPlayerTokens.ScrubThumbSize)) {
                    val thumb = thumbSizeOf(scrubProgress.value, snapProgress.value).toSize()
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset((size.width - thumb.width) / 2f, (size.height - thumb.height) / 2f),
                        size = thumb,
                        cornerRadius = CornerRadius(thumb.width / 2f),
                    )
                }
            },
            track = { sliderState ->
                val playedColor = VideoPlayerTokens.Accent
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(VideoPlayerTokens.ScrubChapterHeight)
                        .onGloballyPositioned { scrub.trackBounds = it.boundsInRoot() },
                ) {
                    val progress = scrubProgress.value
                    val thumb = sliderState.coercedValueAsFraction
                    // Where the video is, playing on under a scrub - not where the thumb has been taken.
                    val playedMs = if (scrub.isActive) position.positionMs else shownMs
                    val raisedChapter = chapters.indexAt((thumb * durationMs).toLong()) ?: 0
                    val chapterHeight = lerp(VideoPlayerTokens.SeekTrackHeight, VideoPlayerTokens.ScrubTrackHeight, progress).toPx()
                    val raisedHeight = lerp(VideoPlayerTokens.SeekTrackHeight, VideoPlayerTokens.ScrubChapterHeight, progress).toPx()
                    drawSeekLine(
                        chapterStarts = chapterStarts,
                        played = fractionOf(playedMs, durationMs),
                        downloaded = downloadedFraction,
                        scrubbed = thumb.takeIf { scrub.isActive },
                        thumb = thumb,
                        thumbWidth = thumbSizeOf(progress, snapProgress.value).width.toPx(),
                        heightOf = { chapter -> if (chapter == raisedChapter) raisedHeight else chapterHeight },
                        playedColor = playedColor,
                    )
                    if (bookmarksMs.isNotEmpty()) {
                        drawBookmarks(
                            bookmarks = bookmarksMs.map { fractionOf(it, durationMs) },
                            thumb = thumb,
                            clearance = thumbSizeOf(progress, snapProgress.value).width.toPx() / 2f + VideoPlayerTokens.ThumbClearance.toPx(),
                            diameter = lerp(VideoPlayerTokens.BookmarkSize, VideoPlayerTokens.ScrubBookmarkSize, progress).toPx(),
                        )
                    }
                    val reveal = heatmapReveal.value
                    if (replayHeights != null && reveal > 0f) {
                        drawReplayHeatmap(
                            heights = replayHeights,
                            bottom = (size.height - VideoPlayerTokens.ScrubChapterHeight.toPx()) / 2f - VideoPlayerTokens.HeatmapGap.toPx(),
                            peak = VideoPlayerTokens.HeatmapHeight.toPx() * reveal,
                            alpha = reveal,
                        )
                    }
                }
            },
            modifier = modifier,
        )
    }
}

/** How far the video is - or a scrub has reached, as the bar stands. */
@Composable
internal fun VideoElapsedTime(position: VideoPosition, durationMs: Long, scrub: VideoScrubState, modifier: Modifier = Modifier) {
    PlayerElapsedTime(
        positionMs = scrub.shownPositionMs(position.positionMs),
        color = VideoPlayerTokens.ContentColor,
        modifier = modifier.width(playbackTimeWidth(durationMs, isEndTime = false)),
    )
}

/** The time at the seek bar's end, from where the bar stands - see [PlayerEndTime]. */
@Composable
internal fun VideoEndTime(
    position: VideoPosition,
    durationMs: Long,
    scrub: VideoScrubState,
    showsTotalDuration: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlayerEndTime(
        positionMs = scrub.shownPositionMs(position.positionMs),
        durationMs = durationMs,
        showsTotalDuration = showsTotalDuration,
        onToggle = onToggle,
        color = VideoPlayerTokens.ContentColor,
        modifier = modifier.width(playbackTimeWidth(durationMs, isEndTime = true)),
    )
}

/** Both times, beneath the seek bar - see [PlayerTimes]. */
@Composable
internal fun VideoTimes(
    position: VideoPosition,
    durationMs: Long,
    scrub: VideoScrubState,
    showsTotalDuration: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlayerTimes(scrub.shownPositionMs(position.positionMs), durationMs, showsTotalDuration, onToggle, VideoPlayerTokens.ContentColor, modifier)
}

/** The thumb, swollen as far as a scrub has [scrubbed] in - and back as far as it has [snapped] to where the video is. */
private fun thumbSizeOf(scrubbed: Float, snapped: Float): DpSize =
    lerp(lerp(VideoPlayerTokens.ThumbSize, VideoPlayerTokens.ScrubThumbSize, scrubbed), VideoPlayerTokens.ThumbSize, snapped)

internal fun fractionOf(positionMs: Long, durationMs: Long): Float =
    if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

/** Where each of [chapters] starts along a video [durationMs] long, from 0 to 1 - the first at the start, whenever it begins. */
internal fun chapterStartsOf(chapters: List<VideoChapter>, durationMs: Long): List<Float> =
    chapters.mapIndexed { index, chapter -> if (index == 0) 0f else fractionOf(chapter.startMs, durationMs) }

/**
 * The seek line, every place along it a fraction of it from 0 to 1: a piece for each chapter starting at [chapterStarts] - the
 * whole line, for none - parted by a gap, and cleared around the [thumb], [thumbWidth] wide, where there is one: from every
 * piece it reaches, a chapter's end and the next one's start alike. Each piece, [heightOf] its chapter tall, is filled as far as
 * the video is [downloaded], where it plays as it downloads, then as far as a scrub has [scrubbed] to, then as far as it has
 * [played], in [playedColor].
 */
internal fun DrawScope.drawSeekLine(
    chapterStarts: List<Float>,
    played: Float,
    downloaded: Float?,
    scrubbed: Float?,
    thumb: Float?,
    thumbWidth: Float,
    heightOf: (chapter: Int) -> Float,
    playedColor: Color,
) {
    val width = size.width
    val gap = VideoPlayerTokens.ChapterGap.toPx()
    val clearance = thumbWidth / 2f + VideoPlayerTokens.ThumbClearance.toPx()
    val thumbX = thumb?.times(width)
    val starts = chapterStarts.ifEmpty { listOf(0f) }
    starts.forEachIndexed { chapter, start ->
        val from = start * width + if (chapter == 0) 0f else gap / 2f
        val to = starts.getOrElse(chapter + 1) { 1f } * width - if (chapter == starts.lastIndex) 0f else gap / 2f
        // What is left of the chapter either side of the thumb's clearance - the whole of it where the thumb is not over it.
        val pieces = if (thumbX == null) {
            listOf(from to to)
        } else {
            listOf(from to minOf(to, thumbX - clearance), maxOf(from, thumbX + clearance) to to)
        }
        for ((pieceFrom, pieceTo) in pieces) {
            if (pieceTo - pieceFrom < 1f) continue
            drawSeekPiece(pieceFrom, pieceTo, heightOf(chapter), played * width, downloaded?.times(width), scrubbed?.times(width), playedColor)
        }
    }
}

/** One piece of the seek line, from [from] to [to] - pixels from where the line starts - filled to each place given. */
private fun DrawScope.drawSeekPiece(
    from: Float,
    to: Float,
    height: Float,
    playedX: Float,
    downloadedX: Float?,
    scrubbedX: Float?,
    playedColor: Color,
) {
    val top = (size.height - height) / 2f
    fun fill(upTo: Float, color: Color) {
        val end = minOf(to, upTo)
        if (end > from) drawRect(color, Offset(from, top), Size(end - from, height))
    }
    val shape = Path().apply {
        addRoundRect(RoundRect(from, top, to, top + height, CornerRadius(height / 2f)))
    }
    clipPath(shape) {
        fill(to, VideoPlayerTokens.SegmentColor)
        downloadedX?.let { fill(it, VideoPlayerTokens.DownloadedColor) }
        scrubbedX?.let { fill(it, VideoPlayerTokens.ScrubbedColor) }
        fill(playedX, playedColor)
    }
}

/**
 * The [bookmarks] along the seek line - each a fraction of it from 0 to 1 - as ringed
 * dots [diameter] across, over every chapter and gap alike. Those within [clearance] of the [thumb] are left to it.
 */
private fun DrawScope.drawBookmarks(bookmarks: List<Float>, thumb: Float, clearance: Float, diameter: Float) {
    val thumbX = thumb * size.width
    val ring = VideoPlayerTokens.BookmarkRing.toPx()
    for (bookmark in bookmarks) {
        val x = bookmark * size.width
        if (abs(x - thumbX) < clearance) continue
        val centre = Offset(x, size.height / 2f)
        drawCircle(VideoPlayerTokens.BookmarkRingColor, radius = diameter / 2f + ring, center = centre)
        drawCircle(VideoPlayerTokens.BookmarkColor, radius = diameter / 2f, center = centre)
    }
}

/**
 * The Most replayed graph, rising from [bottom] to [peak] above it where the video is most watched: a smooth curve through
 * the middle of each moment, along the track as it runs.
 */
private fun DrawScope.drawReplayHeatmap(heights: FloatArray, bottom: Float, peak: Float, alpha: Float) {
    fun x(moment: Int): Float = size.width * (moment + 0.5f) / heights.size
    fun y(moment: Int): Float = bottom - peak * heights[moment]
    val last = heights.lastIndex
    val path = Path().apply {
        moveTo(0f, bottom)
        lineTo(0f, y(0))
        lineTo(x(0), y(0))
        // Through the middle between each two moments, bent towards the first, so the curve has no corners.
        for (moment in 1..last) {
            quadraticTo(x(moment - 1), y(moment - 1), (x(moment - 1) + x(moment)) / 2f, (y(moment - 1) + y(moment)) / 2f)
        }
        lineTo(x(last), y(last))
        lineTo(size.width, y(last))
        lineTo(size.width, bottom)
        close()
    }
    drawPath(path, VideoPlayerTokens.HeatmapColor, alpha = alpha)
}
