package com.lhacenmed.sona.feature.library

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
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
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.options.OptionsSheet
import com.lhacenmed.sona.feature.library.options.OptionsTarget

/**
 * Every video, listed as the tracks tab's tracks are, and opened in the video player when tapped. The folders
 * holding them are the Folders tab's.
 */
@Composable
fun VideosScreen(
    viewModel: LibraryViewModel,
    selection: SelectionState,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val rows by viewModel.videoRows.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val hasPermission by viewModel.hasPermission.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val videoSections by viewModel.videoSections.collectAsStateWithLifecycle()
    val resumePositionsMs = viewModel.resumePositionsMs.collectAsStateWithLifecycle()
    val watchedVideoIds = viewModel.watchedVideoIds.collectAsStateWithLifecycle()
    val watchFilter by viewModel.watchFilter.collectAsStateWithLifecycle()
    var optionsTarget by remember { mutableStateOf<OptionsTarget?>(null) }

    LibraryList(
        skeletonCover = CoverArtDefaults.VideoListSize,
        content = rows,
        selection = selection,
        hasPermission = hasPermission,
        isScanning = isScanning,
        emptyTitle = stringResource(watchFilter.emptyTitleRes),
        emptyMessage = if (watchFilter == WatchFilter.ALL) searchEmptyMessage(searchQuery) else stringResource(R.string.watch_filter_empty_message),
        key = { row -> (row as? LibraryRow.Group)?.let { "playlist:${it.playlist.id}" } ?: row.sortedAs.id },
        sectionOf = videoSections?.let { section -> { row -> section(row.sortedAs) } },
        isCurrent = { playback.marks(it) },
        isPlaying = { playback.isPlaying },
        modifier = modifier,
        listState = listState,
        onRefresh = rememberLibraryRefresh(viewModel),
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
        val video = row.sortedAs
        TrackRow(
            track = video,
            // Lambdas, so changing videos recomposes two rows instead of the whole list.
            isCurrent = { playback.marks(video) },
            isPlaying = { playback.isPlaying },
            selection = selection,
            onClick = { viewModel.onVideoClick(video) },
            resumePositionMs = { resumePositionsMs.value[video.id] ?: 0L },
            isWatched = { video.id in watchedVideoIds.value },
            onOpenOptions = {
                optionsTarget = OptionsTarget.ForTrack(
                    video,
                    queueSource = viewModel.tabTracksOf(video),
                    queueParent = PlaybackParent.Videos,
                )
            },
        )
    }

    optionsTarget?.let { target ->
        OptionsSheet(target = target, onDismissRequest = { optionsTarget = null })
    }
}
