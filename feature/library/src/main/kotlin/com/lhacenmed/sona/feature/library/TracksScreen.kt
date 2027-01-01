package com.lhacenmed.sona.feature.library

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import com.lhacenmed.sona.core.designsystem.component.TrackCoverSize
import com.lhacenmed.sona.core.common.format.formatDuration
import com.lhacenmed.sona.core.designsystem.component.INFO_SEPARATOR
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.LibraryRow
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.options.OptionsSheet
import com.lhacenmed.sona.feature.library.options.OptionsTarget

@Composable
fun TracksScreen(
    viewModel: LibraryViewModel,
    selection: SelectionState,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val rows by viewModel.trackRows.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val hasPermission by viewModel.hasPermission.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val trackSections by viewModel.trackSections.collectAsStateWithLifecycle()
    val trackLyricLines by viewModel.trackLyricLines.collectAsStateWithLifecycle()
    var optionsTarget by remember { mutableStateOf<OptionsTarget?>(null) }

    LibraryList(
        skeletonCover = TrackCoverSize,
        content = rows,
        selection = selection,
        hasPermission = hasPermission,
        isScanning = isScanning,
        emptyTitle = stringResource(R.string.library_no_tracks_found),
        emptyMessage = searchEmptyMessage(searchQuery),
        key = { row -> (row as? LibraryRow.Group)?.let { "playlist:${it.playlist.id}" } ?: row.sortedAs.id },
        modifier = modifier,
        listState = listState,
        onRefresh = rememberLibraryRefresh(viewModel),
        sectionOf = trackSections?.let { section -> { row -> section(row.sortedAs) } },
        isCurrent = { playback.marks(it) },
        isPlaying = { playback.isPlaying },
    ) { row ->
        if (row is LibraryRow.Group) {
            PlaylistGroupRow(
                group = row,
                isCurrent = { playback.marks(row) },
                isPlaying = { playback.isPlaying },
                selection = selection,
                onClick = { navigator.go(PlaylistDetailScreen(row.playlist.id)) },
                onOpenOptions = { optionsTarget = OptionsTarget.ForPlaylist(row.playlist) },
            )
            return@LibraryList
        }
        val track = row.sortedAs
        TrackRow(
            track = track,
            // Lambdas, so changing songs recomposes two rows instead of the whole list.
            isCurrent = { playback.marks(track) },
            isPlaying = { playback.isPlaying },
            selection = selection,
            onClick = { viewModel.onTrackClick(track) },
            onOpenOptions = {
                optionsTarget = OptionsTarget.ForTrack(track, queueSource = viewModel.tabTracksOf(track))
            },
            // A track the search found by its lyrics alone says why, with the line it found.
            subtitle = trackLyricLines[track.id]?.let { line -> "♪ $line" }
                // The library's own line for a track: who it is by, and how long it is.
                ?: "${track.artist}$INFO_SEPARATOR${formatDuration(track.durationMs)}",
        )
    }

    optionsTarget?.let { target ->
        OptionsSheet(target = target, onDismissRequest = { optionsTarget = null })
    }
}
