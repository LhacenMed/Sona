@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.feature.video.panel

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.datastore.SubtitleTextSize
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.feature.playback.MediaTrack
import com.lhacenmed.sona.feature.video.PlayerText
import com.lhacenmed.sona.feature.video.R
import com.lhacenmed.sona.feature.video.VideoPlayerTokens
import com.lhacenmed.sona.feature.video.VideoPlayerType
import com.lhacenmed.sona.feature.video.displayName
import com.lhacenmed.sona.feature.video.formatDelay
import com.lhacenmed.sona.feature.video.subtitle.SubtitleSource
import com.lhacenmed.sona.feature.video.subtitle.SubtitleUiState
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay

/**
 * What the video is heard and read in, side by side, and how its sound and subtitles line up and look - each change seen at once
 * on the video beside it, which is why the panel stays open as a choice is made.
 *
 * Only a file's lines can be moved in time: the player plays a file's own tracks at their own times.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TracksPanel(
    audioTracks: List<MediaTrack>,
    subtitles: SubtitleUiState,
    textSize: SubtitleTextSize,
    onSelectAudio: (MediaTrack) -> Unit,
    onSelectSubtitle: (SubtitleSource) -> Unit,
    onCopySubtitle: (SubtitleSource) -> Unit,
    onAddFile: () -> Unit,
    /** Null where subtitles cannot be added in a language - see [SubtitleUiState.canAddLanguage] - which leaves it out. */
    onAddLanguage: (() -> Unit)?,
    soundDelayMs: Long,
    onSoundDelayChange: (Long) -> Unit,
    onTextSizeChange: (SubtitleTextSize) -> Unit,
    onOffsetChange: (Long) -> Unit,
    onClose: () -> Unit,
) {
    PanelHeader(stringResource(R.string.video_tracks), onClose)
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            PanelSectionTitle(stringResource(R.string.video_tracks_audio))
            // A file names a sound's language and no more: two of one - Chinese, simplified and traditional - are numbered.
            val names = audioTracks.mapIndexed { index, track -> track.displayName(index) }
            audioTracks.forEachIndexed { index, track ->
                val name = names[index]
                val label = if (names.count { it == name } > 1) "$name (${names.take(index + 1).count { it == name }})" else name
                PanelChoiceRow(label, track.isSelected, { onSelectAudio(track) })
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            PanelSectionTitle(stringResource(R.string.video_tracks_subtitles))
            SubtitleChoices(subtitles, onSelectSubtitle, onCopySubtitle)
            PanelActionRow(SonaIcons.Add, stringResource(R.string.video_tracks_add_file), onAddFile, color = VideoPlayerTokens.TertiaryContent)
            onAddLanguage?.let { PanelActionRow(SonaIcons.Translate, stringResource(DesignR.string.action_add_language), it, color = VideoPlayerTokens.TertiaryContent) }
        }
    }
    PanelDivider()
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp),
    ) {
        // Small on purpose, as the row is laid out: Material would otherwise widen each to its touch target.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            DelayControl(
                label = stringResource(R.string.video_tracks_sound_delay),
                delayMs = soundDelayMs,
                stepMs = VideoPlayerTokens.SOUND_DELAY_STEP_MS,
                decimals = 2,
                isEnabled = audioTracks.isNotEmpty(),
                onChange = onSoundDelayChange,
            )
            DelayControl(
                label = stringResource(R.string.video_tracks_sync),
                delayMs = subtitles.offsetMs,
                stepMs = VideoPlayerTokens.SYNC_STEP_MS,
                decimals = 1,
                isEnabled = subtitles.source is SubtitleSource.FromFile,
                onChange = onOffsetChange,
            )
            SizeControl(textSize, onTextSizeChange)
        }
    }
}

/**
 * Each subtitle there is to show, and Off - each but Off copied whole on a long press: attached and beside the video, those
 * added in a language, by their language, then the video's own.
 */
@Composable
private fun SubtitleChoices(subtitles: SubtitleUiState, onSelect: (SubtitleSource) -> Unit, onCopy: (SubtitleSource) -> Unit) {
    val source = subtitles.source
    val copyLabel = stringResource(R.string.video_subtitle_copy)
    val isDefaultShowingNothing = source == SubtitleSource.PlayerDefault && subtitles.tracks.none { it.isSelected }
    PanelChoiceRow(
        label = stringResource(R.string.video_tracks_off),
        isChosen = source == SubtitleSource.Off || isDefaultShowingNothing,
        onClick = { onSelect(SubtitleSource.Off) },
    )
    (listOfNotNull(subtitles.attached) + subtitles.sideFiles + subtitles.translations).forEach { file ->
        val fileSource = SubtitleSource.FromFile(file)
        PanelChoiceRow(
            label = file.name,
            isChosen = (source as? SubtitleSource.FromFile)?.subtitle == file,
            onClick = { onSelect(fileSource) },
            onLongClick = { onCopy(fileSource) },
            longClickLabel = copyLabel,
        )
    }
    subtitles.tracks.forEachIndexed { index, track ->
        val isShowing = when (source) {
            is SubtitleSource.Embedded -> source.track.groupIndex == track.groupIndex && source.track.trackIndex == track.trackIndex
            SubtitleSource.PlayerDefault -> track.isSelected
            else -> false
        }
        val trackSource = SubtitleSource.Embedded(track)
        PanelChoiceRow(
            label = track.displayName(index),
            isChosen = isShowing,
            onClick = { onSelect(trackSource) },
            onLongClick = { onCopy(trackSource) },
            longClickLabel = copyLabel,
        )
    }
}

/** One of the controls at the panel's foot, under its [label], which says what it is about. */
@Composable
private fun LabelledControl(label: String, control: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PlayerText(label, VideoPlayerType.PanelLabel, color = VideoPlayerTokens.SecondaryContent)
        control()
    }
}

@Composable
private fun SizeControl(textSize: SubtitleTextSize, onChange: (SubtitleTextSize) -> Unit) {
    LabelledControl(stringResource(R.string.video_subtitle_size)) {
        PanelSegmentGroup {
            SubtitleTextSize.entries.forEach { size ->
                PanelSegmentButton(
                    label = stringResource(size.shortLabel),
                    isChosen = size == textSize,
                    onClick = { onChange(size) },
                )
            }
        }
    }
}

private val SubtitleTextSize.shortLabel: Int
    get() = when (this) {
        SubtitleTextSize.SMALL -> R.string.video_subtitle_size_small
        SubtitleTextSize.MEDIUM -> R.string.video_subtitle_size_medium
        SubtitleTextSize.LARGE -> R.string.video_subtitle_size_large
    }

/** How much later than the picture something comes - earlier while negative - by steps of [stepMs]; a tap on it puts it back to none. */
@Composable
private fun DelayControl(label: String, delayMs: Long, stepMs: Long, decimals: Int, isEnabled: Boolean, onChange: (Long) -> Unit) {
    val latestDelayMs by rememberUpdatedState(delayMs)
    val earlier = stringResource(R.string.video_subtitle_sync_earlier_symbol)
    val later = stringResource(R.string.video_subtitle_sync_later_symbol)
    LabelledControl(label) {
        PanelSegmentGroup {
            PanelSegmentButton(
                label = earlier,
                description = "$label $earlier",
                isChosen = false,
                isEnabled = isEnabled,
                onHeldStep = { onChange(latestDelayMs - stepMs) },
            )
            PanelSegmentButton(
                label = formatDelay(delayMs, decimals),
                isChosen = false,
                isEnabled = isEnabled,
                // As wide whatever it says, so the buttons stay under the finger.
                minWidth = 68.dp,
                onClick = { onChange(0L) },
            )
            PanelSegmentButton(
                label = later,
                description = "$label $later",
                isChosen = false,
                isEnabled = isEnabled,
                onHeldStep = { onChange(latestDelayMs + stepMs) },
            )
        }
    }
}

/**
 * One small button of a [PanelSegmentGroup]. It acts on a tap through [onClick], or - with [onHeldStep] - on every step
 * of a press: once at once and repeatedly while held, so a long way can be covered without tapping it all out.
 */
@Composable
private fun PanelSegmentButton(
    label: String,
    isChosen: Boolean,
    isEnabled: Boolean = true,
    /** What a screen reader says, where [label] alone does not tell. */
    description: String = label,
    minWidth: Dp = 36.dp,
    onClick: () -> Unit = {},
    onHeldStep: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    // A press has already taken its step by the time its click arrives; a click with no press - a screen reader's - has not.
    val steppedByPress = remember { booleanArrayOf(false) }
    if (onHeldStep != null) {
        val isPressed by interactionSource.collectIsPressedAsState()
        val latestStep by rememberUpdatedState(onHeldStep)
        LaunchedEffect(isPressed, isEnabled) {
            if (!isPressed || !isEnabled) return@LaunchedEffect
            steppedByPress[0] = true
            latestStep()
            delay(VideoPlayerTokens.SYNC_REPEAT_DELAY_MS.milliseconds)
            while (true) {
                latestStep()
                delay(VideoPlayerTokens.SYNC_REPEAT_MS.milliseconds)
            }
        }
    }
    TextButton(
        onClick = {
            onClick()
            if (!steppedByPress[0]) onHeldStep?.invoke()
            steppedByPress[0] = false
        },
        enabled = isEnabled,
        shapes = buttonPressShapes(),
        interactionSource = interactionSource,
        colors = ButtonDefaults.textButtonColors(
            containerColor = if (isChosen) VideoPlayerTokens.SegmentChosen else Color.Transparent,
            contentColor = if (isChosen) VideoPlayerTokens.ContentColor else VideoPlayerTokens.SecondaryContent,
            disabledContentColor = VideoPlayerTokens.DimmedContent,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp),
        modifier = Modifier.height(32.dp).widthIn(min = minWidth).semantics { contentDescription = description },
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium.merge(VideoPlayerType.PanelSegment))
    }
}
