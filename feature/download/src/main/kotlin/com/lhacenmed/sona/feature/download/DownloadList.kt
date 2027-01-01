package com.lhacenmed.sona.feature.download

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.LocalDragSelection
import com.lhacenmed.sona.core.designsystem.component.LocalRowReveal
import com.lhacenmed.sona.core.designsystem.component.ListSkeletonRows
import com.lhacenmed.sona.core.designsystem.component.listRowReveal
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.component.SonaListRow
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.TopBarSelection
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaConfirmationDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.namedOrCounted
import com.lhacenmed.sona.core.designsystem.component.dragSelection
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.rememberDragSelection
import com.lhacenmed.sona.core.designsystem.component.rememberSelectionState
import com.lhacenmed.sona.core.designsystem.component.section.rememberSectionListState
import com.lhacenmed.sona.core.designsystem.component.section.section
import com.lhacenmed.sona.core.designsystem.component.selectAllAction
import com.lhacenmed.sona.core.designsystem.component.toTopBarSelection
import com.lhacenmed.sona.core.designsystem.component.watchedRow
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.Download
import com.lhacenmed.sona.core.model.DownloadStatus
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.feature.download.browser.BrowserScreen
import kotlinx.coroutines.launch

/** Downloads listed under one heading - [actions] beside it - each batch's as one: see [listedOf]. */
internal class DownloadGroup(val key: String, val title: String, val downloads: List<Download>, val actions: List<TopBarAction> = emptyList())

/** What a list of downloads has open over it, and which of them are selected - the one state Downloads and History share. */
@Stable
internal class DownloadListState(val selection: SelectionState) {
    /** The download opened in its sheet, followed by its id as it goes, from downloading to saved. */
    var openedId by mutableStateOf<Long?>(null)
    var isChoosingSelectionOptions by mutableStateOf(false)
    var isDeleting by mutableStateOf(false)
}

@Composable
internal fun rememberDownloadListState(): DownloadListState {
    val selection = rememberSelectionState()
    return remember(selection) { DownloadListState(selection) }
}

/** The bar's selection mode over [listed]: Select all and Delete, everything else in the selection's options. */
@Composable
internal fun DownloadListState.topBarSelection(listed: List<Download>): TopBarSelection? = if (!selection.isActive) null else selection.toTopBarSelection(
    actions = listOf(
        selection.selectAllAction(listedOf(listOf(listed)).flatten().map(ListedDownload::key)),
        TopBarAction(stringResource(DesignR.string.action_delete), SonaIcons.Delete) { isDeleting = true },
    ),
    onMoreOptions = { isChoosingSelectionOptions = true },
)

/**
 * [groups] in one list, beneath [header] - each download a row: played with a tap once saved, opened otherwise, selected by a
 * long press and a drag across its neighbours.
 */
@Composable
internal fun DownloadList(
    groups: List<DownloadGroup>,
    isLoading: Boolean,
    viewModel: DownloadViewModel,
    state: DownloadListState,
    header: LazyListScope.() -> Unit = {},
    footer: LazyListScope.() -> Unit = {},
) {
    val navigator = LocalNavigator.current
    val running by viewModel.running.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val sectionState = rememberSectionListState()
    val downloads = groups.map(DownloadGroup::downloads)
    val listed = remember(downloads) { listedOf(downloads) }
    val keys = remember(listed) { listed.flatten().map(ListedDownload::key) }
    val dragSelection = rememberDragSelection(state.selection, listState, keys)

    CompositionLocalProvider(LocalDragSelection provides dragSelection, LocalRowReveal provides listRowReveal(isLoading)) {
        FastScroller(listState, Modifier.fillMaxSize()) { overscrollEffect ->
            LazyColumn(
                state = listState,
                overscrollEffect = overscrollEffect,
                modifier = Modifier.fillMaxSize().dragSelection(dragSelection),
                contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
            ) {
                header()
                if (isLoading) item(key = "loading-downloads") { ListSkeletonRows(cover = CoverArtDefaults.VideoListSize) }
                var isFirst = true
                groups.zip(listed).filter { (_, rows) -> rows.isNotEmpty() }.forEach { (group, rows) ->
                    section(key = group.key, title = group.title, state = sectionState, actions = group.actions, hasDividerAbove = !isFirst) {
                        items(rows, key = ListedDownload::key) { row ->
                            when (row) {
                                is ListedDownload.One -> DownloadRow(
                                    download = row.download,
                                    running = running[row.download.id],
                                    selection = state.selection,
                                    viewModel = viewModel,
                                    // Among the rest of its list, as a row of the library plays.
                                    onPlay = { viewModel.onPlayAmong(row.download, rows.mapNotNull { (it as? ListedDownload.One)?.download }) },
                                    onOpen = { state.openedId = row.download.id },
                                )
                                is ListedDownload.Batch -> BatchRow(row.batch, state.selection, viewModel, onOpen = { navigator.go(DownloadBatchScreen(row.batch.key, row.batch.title)) })
                            }
                        }
                    }
                    isFirst = false
                }
                footer()
            }
        }
    }
}

/** A large title over a list, and under it, where it has one, a line of where things stand - the screen's name, as Seal's home writes it. */
internal fun LazyListScope.screenTitle(title: String, summary: String? = null) {
    item(key = "screen-title") {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.displaySmall)
            summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

/** The sheets and the dialog a list of downloads opens over itself: one download, the selection's options, deleting the selection. */
@Composable
internal fun DownloadListSheets(state: DownloadListState, listed: List<Download>, viewModel: DownloadViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selection = state.selection
    val selected = selectedOf(listed, selection)

    val all by viewModel.downloads.collectAsStateWithLifecycle()
    // Found among every download, not only those listed: a batch's videos are opened from its sheet.
    all.orEmpty().firstOrNull { it.id == state.openedId }?.let { download ->
        DownloadSheet(download, viewModel, onDismiss = { state.openedId = null })
    }

    if (state.isChoosingSelectionOptions) {
        SelectionOptionsSheet(
            selected = selected,
            viewModel = viewModel,
            onShareLinks = {
                val links = selected.joinToString("\n") { it.url }
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, links), null))
            },
            onDone = selection::clear,
            onDismiss = { state.isChoosingSelectionOptions = false },
        )
    }

    if (state.isDeleting) {
        val ids = selected.map(Download::id)
        SonaConfirmationDialog(
            title = context.resources.getQuantityString(R.plurals.download_delete_title, ids.size, ids.size),
            icon = SonaIcons.Delete,
            message = stringResource(R.string.download_delete_message, namedOrCounted(selected.map { it.title }, R.plurals.download_delete_count)),
            confirmLabel = stringResource(DesignR.string.action_delete),
            successMessage = context.resources.getQuantityString(R.plurals.download_deleted_count, ids.size, ids.size),
            failureMessage = stringResource(R.string.download_delete_failed),
            onDismiss = { state.isDeleting = false },
            operation = { onFinished ->
                scope.launch {
                    val isDeleted = viewModel.onDelete(ids)
                    selection.clear()
                    onFinished(isDeleted)
                }
            },
        )
    }
}

/**
 * One download: what it is, who made it and what it is kept as, then where it stands - filled from behind as far as it has got
 * - and its one button, as it stands: pause, resume, its fix. Tapped, it opens; its button hides while the list is being
 * selected from. Saved, it is the library's own row: tapped, it plays; its video as far on, faded once watched, marked while
 * playing; and what else there is to it behind its options button.
 */
@Composable
internal fun DownloadRow(
    download: Download,
    running: RunningDownload?,
    selection: SelectionState,
    viewModel: DownloadViewModel,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    val missingFiles by viewModel.missingFiles.collectAsStateWithLifecycle()
    val isMissing = download.id in missingFiles
    val heldAll by viewModel.held.collectAsStateWithLifecycle()
    val held = heldAll[download.id]
    val networkWait by viewModel.networkWait.collectAsStateWithLifecycle()
    val isSaved = download.status == DownloadStatus.DONE && !isMissing
    val savedTracks by viewModel.savedTracks.collectAsStateWithLifecycle()
    val track = savedTracks[download.id]?.takeIf { isSaved }
    val resumePositionsMs = viewModel.resumePositionsMs.collectAsStateWithLifecycle()
    val watchedVideoIds by viewModel.watchedVideoIds.collectAsStateWithLifecycle()
    val (playingId, isPlaying) = viewModel.playing.collectAsStateWithLifecycle().value
    val isCurrent = track != null && track.id == playingId
    Box {
        rowFillOf(download, running, held)?.let { RowProgressFill(it.fraction) }
        SonaListRow(
            title = download.song?.title ?: running?.title ?: download.title ?: hostOf(download.url),
            subtitle = rowMeta(context, download),
            selection = selection,
            selectionKey = download.id,
            onClick = if (isSaved) onPlay else onOpen,
            onOpenOptions = onOpen.takeIf { isSaved },
            modifier = Modifier.watchedRow(track != null && track.id in watchedVideoIds && !isCurrent),
            isCurrent = isCurrent,
            containerColor = Color.Transparent,
            supporting = { RowStatusLine(rowStatus(context, download, running, held, networkWait, isMissing)) },
            trailing = if (selection.isActive || isSaved) null else ({
                DownloadRowButton(download, running, isMissing, viewModel, onFix = {
                    applyFix(context, viewModel, download, onOpenPage = { navigator.go(BrowserScreen(page = download.url)) })
                })
            }),
            cover = { isSelected ->
                DownloadCover(download, isSelected, track, watchedMs = { track?.let { resumePositionsMs.value[it.id] } ?: 0L }, isCurrent = isCurrent, isPlaying = isPlaying)
            },
        )
    }
}
