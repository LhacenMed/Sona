package com.lhacenmed.sona.feature.settings.manage

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.format.formatDuration
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.component.SonaEmptyState
import com.lhacenmed.sona.core.designsystem.component.SonaListRow
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.HiddenRecording
import com.lhacenmed.sona.core.model.RecordingReason
import com.lhacenmed.sona.core.model.toTrack
import com.lhacenmed.sona.feature.explorer.ExplorerPreviewViewModel
import com.lhacenmed.sona.feature.settings.R

/** The recordings left out of the library, each saying why: a press listens to one, and those [picks] holds can be let back in. */
@Composable
internal fun HiddenRecordings(recordings: List<HiddenRecording>, picks: SelectionState) {
    if (recordings.isEmpty()) {
        SonaEmptyState(title = stringResource(R.string.excluded_recordings_empty_title), message = stringResource(R.string.excluded_recordings_empty_body))
        return
    }
    val previewViewModel: ExplorerPreviewViewModel = hiltViewModel()
    val preview by previewViewModel.preview.collectAsStateWithLifecycle()
    DisposableEffect(previewViewModel) { onDispose(previewViewModel::stop) }
    val listState = rememberLazyListState()
    FastScroller(listState, Modifier.fillMaxSize()) { overscrollEffect ->
        LazyColumn(
            state = listState,
            overscrollEffect = overscrollEffect,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
        ) {
            item(key = "note") {
                Text(
                    text = stringResource(R.string.excluded_recordings_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 8.dp),
                )
            }
            items(recordings, key = { it.path }) { recording ->
                val track = recording.toTrack()
                val isCurrent = preview?.trackId == track.id
                SonaListRow(
                    title = recording.title,
                    subtitle = "${stringResource(recording.reason.labelRes)} · ${formatDuration(recording.durationMs)}",
                    selection = picks,
                    selectionKey = recording.path,
                    onClick = { previewViewModel.play(track) },
                    onOpenOptions = null,
                    isCurrent = isCurrent,
                    trailing = { Icon(if (isCurrent && preview?.isPlaying == true) SonaIcons.Pause else SonaIcons.Play, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    cover = { isSelected -> RecordingCover(isSelected) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/** A recording has no picture of its own: a microphone stands for it - or, once picked, a tick. */
@Composable
private fun RecordingCover(isSelected: Boolean) {
    Surface(
        shape = RoundedCornerShape(CoverArtDefaults.ListCornerRadius),
        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(CoverArtDefaults.ListSize),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(if (isSelected) SonaIcons.Check else SonaIcons.Recording, contentDescription = null) }
    }
}

private val RecordingReason.labelRes: Int
    @StringRes get() = when (this) {
        RecordingReason.VOICE_MESSAGE -> R.string.excluded_reason_voice_message
        RecordingReason.VOICE_MEMO -> R.string.excluded_reason_voice_memo
        RecordingReason.CALL -> R.string.excluded_reason_call
        RecordingReason.VOICE_QUALITY -> R.string.excluded_reason_voice_quality
    }
