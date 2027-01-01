package com.lhacenmed.sona.feature.library.move

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaEmptyState
import com.lhacenmed.sona.core.designsystem.component.SonaFolderCover
import com.lhacenmed.sona.core.designsystem.component.SonaListRow
import com.lhacenmed.sona.core.designsystem.component.SonaPathBar
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.dialog.namedMedia
import com.lhacenmed.sona.core.designsystem.component.fab.ExtendedFloatingActionButtonContent
import com.lhacenmed.sona.core.designsystem.component.fab.SonaExtendedFloatingActionButtons
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.explorer.rememberExplorerNavigation
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.playlist.FolderNameDialog
import com.lhacenmed.sona.feature.tageditor.rememberFileAccessRequest
import kotlinx.coroutines.launch

/**
 * Choosing the folder the files of [trackIds] are moved to: the device's folders, walked through within this one screen - a press
 * opens one, Back goes up - and a button that moves them into the one open.
 */
data class MoveFilesScreen(val trackIds: List<Long>) : Screen {

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.current
        val scope = rememberCoroutineScope()
        val viewModel = hiltViewModel<MoveFilesViewModel, MoveFilesViewModel.Factory>(creationCallback = { factory -> factory.create(trackIds) })
        val tracks by viewModel.tracks.collectAsStateWithLifecycle()
        val move by viewModel.move.collectAsStateWithLifecycle()
        val navigation = rememberExplorerNavigation(start = viewModel.start)
        val open = navigation.open
        val isMoving = move?.isOver == false
        var isNamingFolder by rememberSaveable { mutableStateOf(false) }
        // A folder made here is read again with the rest.
        var reads by remember { mutableIntStateOf(0) }
        val requestAccess = rememberFileAccessRequest(onGranted = { open?.let(viewModel::moveTo) })
        val named = namedMedia(tracks.map { it.title }, tracks.count { it.isVideo })
        val levels = viewModel.levelsTo(open)
        val openName = levels.lastOrNull()?.name

        LaunchedEffect(move) {
            val ended = move?.takeIf { it.isOver } ?: return@LaunchedEffect
            viewModel.endMove()
            val movedCount = ended.total - ended.failed
            context.toast(
                if (ended.failed == 0) {
                    context.resources.getQuantityString(R.plurals.move_files_done, movedCount, movedCount, ended.folder.name)
                } else {
                    context.resources.getQuantityString(R.plurals.move_files_failed, ended.failed, ended.failed)
                },
            )
            navigator.close()
        }

        BackHandler(enabled = navigation.canGoBack, onBack = navigation::back)
        SonaExtendedFloatingActionButtons(
            listOf(
                ExtendedFloatingActionButtonContent(
                    label = stringResource(R.string.move_files_here, openName.orEmpty()),
                    icon = SonaIcons.MoveFiles,
                    onClick = requestAccess,
                    isPrimary = true,
                    // Not where they all are already.
                    isVisible = open != null && !isMoving && tracks.any { it.folderPath != open },
                ),
            ),
        )

        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(
                title = stringResource(R.string.move_files_title, named),
                onNavigateBack = { if (navigation.canGoBack) navigation.back() else navigator.back() },
                actions = listOf(
                    TopBarAction(label = stringResource(R.string.playlists_new_folder), icon = SonaIcons.CreateNewFolder, enabled = open != null && !isMoving) { isNamingFolder = true },
                ),
            )
            // The storages are a level of their own only where there are several.
            val isStorageLevel = viewModel.storages.size > 1
            SonaPathBar(
                levels = listOfNotNull(stringResource(R.string.move_files_storages).takeIf { isStorageLevel }) + levels.map { it.name },
                onOpen = { level -> navigation.open(levels.getOrNull(if (isStorageLevel) level - 1 else level)?.path) },
            )
            move?.takeUnless { it.isOver }?.let { current ->
                LinearWavyProgressIndicator(
                    progress = { current.done / current.total.toFloat() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 8.dp),
                )
                Note(stringResource(R.string.move_files_progress, current.done, current.total))
            }
            if (open != null && viewModel.isExcluded(open)) Note(stringResource(R.string.move_files_excluded))

            val endSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
            AnimatedContent(
                targetState = open,
                transitionSpec = {
                    val direction = (if (navigation.wentBack) -1 else 1) * endSign
                    slideInHorizontally { width -> direction * width } togetherWith slideOutHorizontally { width -> -direction * width }
                },
                modifier = Modifier.weight(1f),
                label = "moveFilesFolder",
            ) { path ->
                val folders by produceState<List<Destination>?>(null, path, reads) { value = viewModel.foldersIn(path) }
                val shown = folders ?: return@AnimatedContent
                if (shown.isEmpty()) {
                    SonaEmptyState(title = stringResource(R.string.move_files_no_folders), message = stringResource(R.string.move_files_no_folders_message))
                    return@AnimatedContent
                }
                val listState = rememberLazyListState()
                FastScroller(listState, Modifier.fillMaxSize()) { overscrollEffect ->
                    LazyColumn(
                        state = listState,
                        overscrollEffect = overscrollEffect,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
                    ) {
                        items(shown, key = { it.path }) { folder ->
                            DestinationRow(folder, onOpen = { if (!isMoving) navigation.open(folder.path) })
                        }
                    }
                }
            }
        }

        if (isNamingFolder && open != null) {
            val folders by produceState(emptyList<Destination>(), open) { value = viewModel.foldersIn(open) }
            FolderNameDialog(
                title = stringResource(R.string.playlists_new_folder),
                confirmLabel = stringResource(R.string.library_create),
                takenNames = folders.map { it.name },
                onDismiss = { isNamingFolder = false },
                onConfirm = { name ->
                    isNamingFolder = false
                    scope.launch {
                        val made = viewModel.createFolder(open, name)
                        reads++
                        if (made != null) navigation.open(made) else context.toast(context.getString(R.string.move_files_folder_failed))
                    }
                },
            )
        }
    }
}

@Composable
internal fun DestinationRow(folder: Destination, onOpen: () -> Unit) {
    SonaListRow(
        title = folder.name,
        subtitle = if (folder.itemCount > 0) pluralStringResource(R.plurals.move_files_items, folder.itemCount, folder.itemCount) else stringResource(R.string.move_files_no_items),
        selection = null,
        selectionKey = null,
        onClick = onOpen,
        onOpenOptions = null,
        trailing = { Icon(SonaIcons.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        cover = { SonaFolderCover(coverArtUris = emptyList(), seed = 0) },
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 8.dp),
    )
}
