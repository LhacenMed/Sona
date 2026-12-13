@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.feature.player.lyrics

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.CompositingStrategy
import com.lhacenmed.sona.feature.playback.Playhead
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeBreathingDotsDefaults
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeBreathingDots
import com.lhacenmed.sona.feature.player.PlayerHorizontalPadding
import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.title
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.sign
import kotlin.math.abs
import com.mocharealm.accompanist.lyrics.ui.composable.lyrics.KaraokeLineText
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeSyllable
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeLine
import com.mocharealm.accompanist.lyrics.core.model.karaoke.KaraokeAlignment
import com.mocharealm.accompanist.lyrics.core.model.ISyncedLine
import com.lhacenmed.sona.core.designsystem.effect.SonaEffects
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.remember
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lhacenmed.sona.core.designsystem.theme.pressMorphingClip

/** The size the line is drawn at, in sp - the player's own, whatever size the sheet's lyrics are set to. */
private const val LYRICS_PREVIEW_TEXT_SIZE = 15f

/** A row's height, as a multiple of the text size. */
private const val LYRICS_PREVIEW_LINE_HEIGHT = 1.35f

/** The full lyrics' breathing dots, at the preview row's size. */
private fun lyricsPreviewDots(color: Color) = KaraokeBreathingDotsDefaults(size = 8.dp, margin = 6.dp, breathingDotsColor = color)

/** How quiet plain lyrics and the lyrics' status are beneath the title - quieter than the artist, so the title leads. */
private const val LYRICS_PREVIEW_ALPHA = 0.56f

/**
 * The line playing, beneath the title - for lyrics that open in a sheet of their own, which a tap on it opens. It is
 * drawn, lit and moved on from as the sheet draws its lines, quieter than the title, the lines before and after it seen
 * only as they slide through its faded top and bottom.
 *
 * It is one row tall - a line too long for it cut short with an ellipsis - between a faded half row above and below,
 * so the player around it stays where it is whatever the track holds: while its lyrics are read, looked for or
 * missing, it says so in their place, as the sheet does.
 */
@Composable
internal fun LyricsPreview(
    lyrics: TrackLyrics,
    playhead: () -> Playhead,
    sliderPositionProvider: () -> Long?,
    lyricsSyncOffset: Int,
    textColor: Color,
    onOpen: () -> Unit,
    lyricsViewModel: LyricsViewModel,
    modifier: Modifier = Modifier,
) {
    val timeline = lyrics.timeline
    val lineHeight = with(LocalDensity.current) { (LYRICS_PREVIEW_TEXT_SIZE * LYRICS_PREVIEW_LINE_HEIGHT).sp.toDp() }
    val fadeHeight = lineHeight / 2
    val lineColor = textColor.copy(alpha = LYRICS_PREVIEW_ALPHA)

    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        // Pressed as an expressive button is, standing out from the keyline by as much as its lines stand their text in - so the
        // text starts on the keyline, as the title's does, and as the lyrics sheet's lines do.
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = PlayerHorizontalPadding - LyricsTextInset)
                .height(lineHeight + fadeHeight * 2)
                .pressMorphingClip(interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    onClickLabel = stringResource(R.string.player_lyrics),
                    onClick = onOpen,
                ),
    ) {
        when {
            timeline == null -> {
                Box(Modifier.fillMaxWidth().padding(horizontal = LyricsTextInset)) {
                    ShimmerHost {
                        TextPlaceholder()
                    }
                }
            }

            timeline.entries.isEmpty() -> {
                // The search and its end cross-fade in place, as in the sheet.
                Crossfade(targetState = lyrics.isFinding, label = "lyricsPreviewFinding") { isFinding ->
                    LyricsPreviewStatus(isFinding = isFinding, textColor = lineColor)
                }
            }

            else -> {
                LyricsPreviewLines(
                    timeline = timeline,
                    playhead = playhead,
                    sliderPositionProvider = sliderPositionProvider,
                    lyricsSyncOffset = lyricsSyncOffset,
                    lineHeight = lineHeight,
                    fadeHeight = fadeHeight,
                    // In the lyrics' own colour, as the full lyrics are: the karaoke line quiets what is not yet sung itself.
                    textColor = textColor,
                )
            }
        }
    }
}

/**
 * The line playing, filled word by word as the full lyrics fill theirs - the same karaoke line - and moved on from as
 * they move on: it slides up out of the faded top as the next slides in from the faded bottom.
 */
@Composable
private fun LyricsPreviewLines(
    timeline: LyricsTimeline,
    playhead: () -> Playhead,
    sliderPositionProvider: () -> Long?,
    lyricsSyncOffset: Int,
    lineHeight: Dp,
    fadeHeight: Dp,
    textColor: Color,
) {
    val content = rememberLyricsContent(timeline)
    val lines = content.syncedLyrics.lines
    val textStyle = lyricsLineTextStyle(LYRICS_PREVIEW_TEXT_SIZE)
    if (!timeline.isSynced || lines.isEmpty()) {
        // Plain lyrics: their first line, as it is.
        Text(
            text = timeline.entries.firstOrNull { it.text.isNotBlank() }?.text.orEmpty(),
            style = textStyle,
            // Nothing sung to set it apart: quiet, beneath the title.
            color = textColor.copy(alpha = LYRICS_PREVIEW_ALPHA),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = LyricsTextInset),
        )
        return
    }

    val positionMs =
        rememberLyricsPlaybackPosition(
            isFollowing = true,
            isShown = true,
            playhead = playhead,
            sliderPositionProvider = sliderPositionProvider,
        )
    val latestSyncOffset = rememberUpdatedState(lyricsSyncOffset)
    val syncPositionMs: () -> Int =
        remember(positionMs) { { syncPositionMs(positionMs.value, latestSyncOffset.value) } }
    // The lines and the pauses between them, in turn, as the full lyrics show them - one row each.
    val steps = remember(content) { content.syncedLyrics.steps() }
    val stepIndex by remember(steps) { derivedStateOf { steps.indexAt(syncPositionMs()) } }

    // Where the rows stand, in rows: eased onto the one showing as the full lyrics scroll onto it.
    val scrolledLines = remember(steps) { Animatable(stepIndex.toFloat()) }
    val animates = rememberUpdatedState(SonaEffects.shouldAnimate)
    LaunchedEffect(scrolledLines) {
        snapshotFlow { stepIndex }.collectLatest { target ->
            val distance = target - scrolledLines.value
            when {
                !animates.value -> scrolledLines.snapTo(target.toFloat())
                // Far from it - a seek: placed beside it first, so only the one line slides.
                abs(distance) > 1.5f -> {
                    scrolledLines.snapTo(target - sign(distance))
                    scrolledLines.animateTo(target.toFloat(), LyricsScrollAnimationSpec)
                }
                else -> scrolledLines.animateTo(target.toFloat(), LyricsScrollAnimationSpec)
            }
        }
    }

    val lineHeightPx = with(LocalDensity.current) { lineHeight.toPx() }
    CompositionLocalProvider(LocalLayoutDirection provides content.layoutDirection) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .smoothFadingEdge(vertical = fadeHeight),
        ) {
            // The row showing and those either side, kept composed so each is ready as it slides in.
            for (index in (stepIndex - 1).coerceAtLeast(0)..(stepIndex + 1).coerceAtMost(steps.lastIndex)) {
                key(index) {
                    val rowModifier =
                        Modifier
                            .fillMaxWidth()
                            .height(lineHeight)
                            .offset(y = fadeHeight)
                            .graphicsLayer {
                                val distance = index - scrolledLines.value
                                translationY = distance * lineHeightPx
                                alpha = (1f - abs(distance)).coerceIn(0f, 1f)
                            }
                    when (val step = steps[index]) {
                        is LyricsStep.Pause ->
                            // On the side the full lyrics draw them, by the screen's edges rather than its direction.
                            Box(
                                contentAlignment = if (step.isRightAligned) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft,
                                modifier = rowModifier.padding(horizontal = LyricsTextInset),
                            ) {
                                KaraokeBreathingDots(
                                    alignment = if (step.isRightAligned) KaraokeAlignment.End else KaraokeAlignment.Start,
                                    startTimeMs = step.start,
                                    endTimeMs = step.end,
                                    currentTimeProvider = syncPositionMs,
                                    defaults = remember(textColor) { lyricsPreviewDots(textColor) },
                                    lineHeight = lineHeight,
                                )
                            }
                        is LyricsStep.Line ->
                            LyricsPreviewLine(
                                line = step.line,
                                syncPositionMs = syncPositionMs,
                                textStyle = textStyle,
                                textColor = textColor,
                                modifier = rowModifier,
                            )
                    }
                }
            }
        }
    }
}

/**
 * [line] on one row, as the full lyrics draw it. One too long for the row slides along it as it is sung, so the
 * words being sung stay in view - seen only between the keylines the title keeps to, faded where it runs on past them.
 */
@Composable
private fun LyricsPreviewLine(
    line: ISyncedLine,
    syncPositionMs: () -> Int,
    textStyle: TextStyle,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    val previewLine = remember(line) { line.asPreviewLine() }
    val textMeasurer = rememberTextMeasurer()
    BoxWithConstraints(modifier = modifier.clipToBounds(), contentAlignment = Alignment.CenterStart) {
        val density = LocalDensity.current
        val textWidthPx =
            remember(previewLine, textStyle, density) {
                textMeasurer.measure(previewLine.text(), textStyle, maxLines = 1, softWrap = false).size.width
            }
        val lineWidthPx = with(density) { (LyricsTextInset * 2 + LyricsPreviewSlack).roundToPx() } + textWidthPx
        val rowWidthPx = constraints.maxWidth
        val overflowPx = (lineWidthPx - rowWidthPx).coerceAtLeast(0)
        val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
        val slidPx = {
            val duration = (previewLine.end - previewLine.start).coerceAtLeast(1)
            overflowPx * ((syncPositionMs() - previewLine.start).toFloat() / duration).coerceIn(0f, 1f)
        }
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.fillMaxSize().then(if (overflowPx > 0) Modifier.withinKeylines(slidPx, overflowPx.toFloat()) else Modifier),
        ) {
            // Done with once it ends, as the full lyrics are with theirs: drawn unlit again - the song's last line too,
            // which no other follows to take its place.
            val isOver by remember(previewLine) { derivedStateOf { syncPositionMs() >= previewLine.end } }
            Crossfade(targetState = isOver, label = "lyricsPreviewLineOver") { over ->
                KaraokeLineText(
                    line = previewLine,
                    currentTimeProvider = if (over) unlit(previewLine) else syncPositionMs,
                    normalLineTextStyle = textStyle,
                    activeColor = textColor,
                    showTranslation = false,
                    showPhonetic = false,
                    textMeasurer = textMeasurer,
                    modifier =
                        Modifier
                            .wrapContentWidth(Alignment.Start, unbounded = true)
                            .requiredWidth(with(density) { (rowWidthPx + overflowPx).toDp() })
                            .wrapContentHeight(unbounded = true)
                            .graphicsLayer { if (overflowPx > 0) translationX = towardsStart * slidPx() },
                )
            }
        }
    }
}

/**
 * Draws only between the keylines - [LyricsTextInset] in from either side, where the line's text starts and the title
 * keeps to - fading out at an edge only where text runs on past it: before it, the [slidPx] already slid by; after it,
 * what of [overflowPx] is still to come.
 */
private fun Modifier.withinKeylines(slidPx: () -> Float, overflowPx: Float) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            val insetPx = LyricsTextInset.toPx()
            val width = (size.width - insetPx * 2).coerceAtLeast(1f)
            val fadePx = LyricsPreviewEdgeFade.toPx()
            val slid = slidPx()
            val before = (minOf(fadePx, slid) / width).coerceIn(0f, 0.5f)
            val after = (minOf(fadePx, overflowPx - slid) / width).coerceIn(0f, 0.5f)
            // The text runs on past the end it is read towards: in a right-to-left line, the left.
            val (left, right) = if (layoutDirection == LayoutDirection.Rtl) after to before else before to after
            clipRect(left = insetPx, right = size.width - insetPx) { this@drawWithContent.drawContent() }
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        0f to (if (left > 0f) Color.Transparent else Color.Black),
                        left to Color.Black,
                        1f - right to Color.Black,
                        1f to (if (right > 0f) Color.Transparent else Color.Black),
                        startX = insetPx,
                        endX = size.width - insetPx,
                    ),
                topLeft = Offset(insetPx, 0f),
                size = Size(width, size.height),
                blendMode = BlendMode.DstIn,
            )
        }

/** How far a long line fades out where it runs on past a keyline. */
private val LyricsPreviewEdgeFade = 16.dp

/** Room left past a line's measured text, so the karaoke line - its words spaced as it spaces them - stays on one row. */
private val LyricsPreviewSlack = 8.dp

/**
 * [this] as one row: no translation, romanization or background vocals beneath it. A line timed as a whole lights at
 * once as it begins, as in the full lyrics.
 */
private fun ISyncedLine.asPreviewLine(): KaraokeLine.MainKaraokeLine =
    when (this) {
        is KaraokeLine ->
            KaraokeLine.MainKaraokeLine(
                syllables = syllables.map { KaraokeSyllable(content = it.content, start = it.start, end = it.end) },
                translation = null,
                alignment = alignment,
                start = start,
                end = end,
                phonetic = null,
                accompanimentLines = null,
            )
        else ->
            KaraokeLine.MainKaraokeLine(
                syllables = listOf(KaraokeSyllable(content = lineText(), start = start, end = start + 1)),
                translation = null,
                alignment = KaraokeAlignment.Start,
                start = start,
                end = end,
                phonetic = null,
                accompanimentLines = null,
            )
    }

/** A time before [line] begins: it drawn as not yet sung - how the karaoke view draws every line not playing. */
private fun unlit(line: KaraokeLine): () -> Int = { line.start - 1 }

private fun KaraokeLine.text(): String = syllables.joinToString("") { it.content }

/**
 * No lines to show: being looked for on the web, or none found - looked for again from the lyrics it opens, where there is
 * room for it. In [textColor], already quiet.
 */
@Composable
private fun LyricsPreviewStatus(isFinding: Boolean, textColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LyricsTextInset),
    ) {
        if (isFinding) {
            CircularWavyProgressIndicator(
                color = textColor,
                trackColor = textColor.copy(alpha = 0.2f),
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.player_lyrics_finding),
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = stringResource(R.string.player_lyrics_not_found),
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Fades the first and last [vertical] of the content out - ArchiveTune's `smoothFadingEdge`. */
internal fun Modifier.smoothFadingEdge(vertical: Dp) =
    graphicsLayer(alpha = 0.99f)
        .drawWithContent {
            drawContent()
            val topPx = vertical.toPx()
            drawRect(
                brush =
                    Brush.verticalGradient(
                        colorStops =
                            arrayOf(
                                0.0f to Color.Transparent,
                                0.3f to Color.Black.copy(alpha = 0.15f),
                                0.5f to Color.Black.copy(alpha = 0.4f),
                                0.7f to Color.Black.copy(alpha = 0.7f),
                                0.85f to Color.Black.copy(alpha = 0.9f),
                                1.0f to Color.Black,
                            ),
                        startY = 0f,
                        endY = topPx,
                    ),
                blendMode = BlendMode.DstIn,
            )
            val bottomPx = vertical.toPx()
            drawRect(
                brush =
                    Brush.verticalGradient(
                        colorStops =
                            arrayOf(
                                0.0f to Color.Black,
                                0.15f to Color.Black.copy(alpha = 0.9f),
                                0.3f to Color.Black.copy(alpha = 0.7f),
                                0.5f to Color.Black.copy(alpha = 0.4f),
                                0.7f to Color.Black.copy(alpha = 0.15f),
                                1.0f to Color.Transparent,
                            ),
                        startY = size.height - bottomPx,
                        endY = size.height,
                    ),
                blendMode = BlendMode.DstIn,
            )
        }
