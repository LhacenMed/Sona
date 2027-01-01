package com.lhacenmed.sona.feature.library.cleanup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.format.formatDuration
import com.lhacenmed.sona.core.common.format.formatFileSize
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.SonaActionButtonGroup
import com.lhacenmed.sona.core.designsystem.component.SonaTrackCover
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaBottomSheet
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.iconButtonPressShapes
import com.lhacenmed.sona.core.model.CopyGroup
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.explorer.ExplorerPreviewViewModel
import com.lhacenmed.sona.feature.library.R

private val ComparedWidth = 168.dp
private val ComparedCoverHeight = 96.dp

/** As tall as a video fits the width of its card. */
private val ComparedVideoHeight = 80.dp

/** The copies of [group] beside each other, to listen to and tell apart: a press on one keeps it, in place of [keptId]. */
@Composable
internal fun CompareCopiesSheet(
    group: CopyGroup,
    keptId: Long,
    playCounts: Map<Long, Int>,
    onKeep: (trackId: Long) -> Unit,
    onDifferent: () -> Unit,
    onDismiss: () -> Unit,
) {
    val previewViewModel: ExplorerPreviewViewModel = hiltViewModel()
    val preview by previewViewModel.preview.collectAsStateWithLifecycle()
    DisposableEffect(previewViewModel) { onDispose(previewViewModel::stop) }
    // Read here rather than inside the buttons: they are built outside composition.
    val differentLabel = stringResource(R.string.clean_up_different)
    val doneLabel = stringResource(DesignR.string.action_done)

    SonaBottomSheet(title = stringResource(R.string.clean_up_compare), onDismissRequest = onDismiss) {
        Text(
            text = listOf(
                if (group.isExact) stringResource(R.string.clean_up_same_file_message) else stringResource(R.string.clean_up_match_message, group.matchPercent),
                stringResource(R.string.clean_up_compare_message),
            ).joinToString(" "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
        ) {
            group.tracks.forEach { track ->
                ComparedCopy(
                    track = track,
                    plays = playCounts[track.id] ?: 0,
                    isKept = track.id == keptId,
                    isPlaying = preview?.trackId == track.id && preview?.isPlaying == true,
                    onKeep = { onKeep(track.id) },
                    onPlay = { previewViewModel.play(track) },
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding).padding(bottom = 8.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            SonaActionButtonGroup {
                // The same bytes are the same, whatever anyone says.
                if (!group.isExact) actionButton(label = differentLabel, onClick = onDifferent)
                actionButton(label = doneLabel, onClick = onDismiss)
            }
        }
    }
}

@Composable
internal fun ComparedCopy(track: Track, plays: Int, isKept: Boolean, isPlaying: Boolean, onKeep: () -> Unit, onPlay: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        selected = isKept,
        onClick = onKeep,
        shape = MaterialTheme.shapes.large,
        color = if (isKept) scheme.secondaryContainer else scheme.surfaceContainerHigh,
        border = if (isKept) BorderStroke(2.dp, scheme.primary) else null,
        modifier = Modifier.width(ComparedWidth),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SonaTrackCover(track = track, height = if (track.isVideo) ComparedVideoHeight else ComparedCoverHeight)
                FilledTonalIconButton(onClick = onPlay, shapes = iconButtonPressShapes()) {
                    Icon(if (isPlaying) SonaIcons.Pause else SonaIcons.Play, contentDescription = stringResource(if (isPlaying) DesignR.string.action_pause else DesignR.string.action_play))
                }
            }
            Text(
                text = track.path.substringAfterLast('/'),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            track.qualityLabel()?.let { Fact(stringResource(R.string.clean_up_quality), it) }
            Fact(stringResource(R.string.clean_up_length), formatDuration(track.durationMs))
            Fact(stringResource(R.string.clean_up_size), formatFileSize(track.sizeBytes))
            Fact(stringResource(R.string.clean_up_folder), track.folderPath.substringAfterLast('/'))
            Fact(stringResource(R.string.clean_up_played), pluralStringResource(R.plurals.clean_up_times, plays, plays))
            Box(modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally)) {
                if (isKept) Badge(stringResource(R.string.clean_up_keep), scheme.primary, scheme.onPrimary) else Badge(stringResource(R.string.clean_up_keep_this), scheme.surfaceContainerHighest, scheme.onSurface)
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
