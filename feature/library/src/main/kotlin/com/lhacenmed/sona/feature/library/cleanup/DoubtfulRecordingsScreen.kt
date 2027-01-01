package com.lhacenmed.sona.feature.library.cleanup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.format.formatDuration
import com.lhacenmed.sona.core.common.format.formatFileSize
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaEmptyState
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.SonaTrackRow
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.rememberSelectionState
import com.lhacenmed.sona.core.designsystem.component.selectAllAction
import com.lhacenmed.sona.core.designsystem.component.toTopBarSelection
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.explorer.ExplorerPreviewViewModel
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.operation.DeleteFromDeviceDialog

/** The songs that may be recordings: a press listens to one, and a selection says what they are - music, or not for the library. */
data object DoubtfulRecordingsScreen : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val viewModel: CleanUpViewModel = hiltViewModel()
        val previewViewModel: ExplorerPreviewViewModel = hiltViewModel()
        val doubtful by viewModel.doubtful.collectAsStateWithLifecycle()
        val preview by previewViewModel.preview.collectAsStateWithLifecycle()
        val selection = rememberSelectionState()
        var deleting by remember { mutableStateOf<List<Track>?>(null) }
        val tracks = doubtful.orEmpty()
        val selected = tracks.filter { selection.isSelected(it.id) }
        DisposableEffect(previewViewModel) { onDispose(previewViewModel::stop) }

        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(
                title = stringResource(R.string.clean_up_doubtful),
                onNavigateBack = navigator::back,
                selection = selection.toTopBarSelection(
                    actions = listOf(
                        selection.selectAllAction(tracks.map { it.id }),
                        TopBarAction(label = stringResource(R.string.clean_up_is_music), icon = SonaIcons.Check) {
                            viewModel.keepAsMusic(selected)
                            selection.clear()
                        },
                        TopBarAction(label = stringResource(R.string.exclude_confirm), icon = SonaIcons.Block) {
                            viewModel.exclude(selected)
                            selection.clear()
                        },
                        TopBarAction(label = stringResource(DesignR.string.action_delete), icon = SonaIcons.Delete) { deleting = selected },
                    ),
                    onMoreOptions = null,
                ),
            )
            if (doubtful?.isEmpty() == true) {
                SonaEmptyState(title = stringResource(R.string.clean_up_none), message = stringResource(R.string.clean_up_doubtful_none))
                return@Column
            }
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
                            text = stringResource(R.string.clean_up_doubtful_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 8.dp),
                        )
                    }
                    items(tracks, key = { it.id }) { track ->
                        SonaTrackRow(
                            track = track,
                            isCurrent = { preview?.trackId == track.id },
                            isPlaying = { preview?.trackId == track.id && preview?.isPlaying == true },
                            selection = selection,
                            selectionKey = track.id,
                            onClick = { previewViewModel.play(track) },
                            onOpenOptions = null,
                            subtitle = listOf(formatDuration(track.durationMs), formatFileSize(track.sizeBytes), track.folderPath.substringAfterLast('/')).joinToString(" · "),
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
        deleting?.let { going -> DeleteFromDeviceDialog(tracks = going, onDismiss = { deleting = null }, onConfirmed = selection::clear) }
    }
}
