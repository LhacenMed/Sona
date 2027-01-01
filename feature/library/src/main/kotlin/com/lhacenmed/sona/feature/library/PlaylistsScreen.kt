package com.lhacenmed.sona.feature.library

import androidx.compose.foundation.layout.Column
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.CollectionCoverSize
import com.lhacenmed.sona.core.designsystem.component.ListSkeletonRows
import com.lhacenmed.sona.core.designsystem.component.revealedRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.EmptyStateAction
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.screen.PlayingRow
import com.lhacenmed.sona.core.designsystem.component.section.rememberSectionListState
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.LocalDragSelection
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.TopBarSearch
import com.lhacenmed.sona.core.designsystem.component.dragSelection
import com.lhacenmed.sona.core.designsystem.component.fab.ExtendedFloatingActionButtonContent
import com.lhacenmed.sona.core.designsystem.component.fab.SonaExtendedFloatingActionButtons
import com.lhacenmed.sona.core.designsystem.component.sheet.sortAction
import com.lhacenmed.sona.core.designsystem.component.swipe.LocalSwipeActions
import com.lhacenmed.sona.core.designsystem.component.rememberDragSelection
import com.lhacenmed.sona.core.designsystem.component.rememberSelectionState
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.ListLayout
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.options.OptionsFollowUps
import com.lhacenmed.sona.feature.library.options.OptionsSheet
import com.lhacenmed.sona.feature.library.options.OptionsSwipe
import com.lhacenmed.sona.feature.library.options.OptionsTarget
import com.lhacenmed.sona.feature.library.options.rememberOptionsActions
import com.lhacenmed.sona.feature.library.options.rememberOptionsSwipeActions
import com.lhacenmed.sona.feature.library.playlist.DeleteFolderDialog
import com.lhacenmed.sona.feature.library.playlist.FolderNameDialog
import com.lhacenmed.sona.feature.library.playlist.NewPlaylistFlow
import com.lhacenmed.sona.feature.library.playlist.PinnedPlaylistTile
import com.lhacenmed.sona.feature.library.playlist.PlaylistShelf
import com.lhacenmed.sona.feature.library.playlist.PlaylistShelvesList
import com.lhacenmed.sona.feature.library.playlist.PlaylistTileRow
import com.lhacenmed.sona.feature.library.playlist.PlaylistsRow
import com.lhacenmed.sona.feature.library.playlist.foldersOf
import com.lhacenmed.sona.feature.library.playlist.key
import com.lhacenmed.sona.feature.library.playlist.shelvesOf
import com.lhacenmed.sona.feature.library.playlist.shownKeys
import com.lhacenmed.sona.feature.library.selection.SelectionKey
import com.lhacenmed.sona.feature.library.selection.SelectionOptionsHost
import com.lhacenmed.sona.feature.library.selection.selectionKeyOf
import com.lhacenmed.sona.feature.library.selection.toLibraryTopBarSelection
import com.lhacenmed.sona.feature.library.sort.SortControl
import com.lhacenmed.sona.feature.library.sort.SortSheet
import kotlinx.coroutines.flow.drop

/** The narrowest a grid's tile is: as many fit across as this allows, two at the least. */
private const val GRID_TILE_MIN_WIDTH_DP = 168

/** Whether [row] is the one playing - the one rule its row and the scroll button to it both go by. */
private fun LibraryPlayback.marks(row: PlaylistsRow): Boolean = when (row) {
    is PlaylistsRow.OfFolder -> row.playlists.any { marks(it) }
    is PlaylistsRow.OfPlaylist -> marks(row.playlist)
}

/**
 * The playlists: every pinned one on a tile of its own, over the rest on shelves by where they came from - see [shelvesOf]: those the
 * user made and the folders they put some in, those downloaded and those of channels. Each shelf shows its first and leads to the
 * rest - a [PlaylistShelfScreen] - and all but the user's own fold away, for as long as the user leaves them so.
 *
 * Favorites and Recent are not listed: each is a shortcut card of its own on the library screen, one
 * tap away already. Nor is Top, which is no playlist but what the app ranks: it is Listening stats', over any period.
 *
 * Creating a playlist is one button, whichever way it starts - empty, from a folder or from a playlist
 * file - see [NewPlaylistFlow]. Importing a file into a playlist that already exists is that playlist's
 * own option.
 *
 * Reached from the Playlists shortcut rather than a tab - the tabs browse the library by one of its
 * own dimensions, and a playlist is not one of those, it is something the user made.
 *
 * Searched, every playlist and folder is listed as one, whatever shelf it stands on.
 */
data object PlaylistsScreen : Screen {
    @Composable
    override fun Content() = PlaylistsPage(PlaylistsPlace.Shelves)
}

/**
 * Everything on one shelf of the playlists - see [PlaylistsScreen] - as a list or a grid. While playlists are selected in the
 * list - not searched - each row has a handle that drags it into an order of the user's own: the Custom sort, see
 * [SortControl.arrange].
 */
internal data class PlaylistShelfScreen(val shelf: PlaylistShelf) : Screen {
    @Composable
    override fun Content() = PlaylistsPage(PlaylistsPlace.OnShelf(shelf))
}

/** The playlists in the folder [name], listed as a shelf's are - see [PlaylistShelfScreen]. */
internal data class PlaylistFolderScreen(val name: String) : Screen {
    @Composable
    override fun Content() {
        // Named anew, it is the folder of its newest name there is: the one before stands until the playlists say the new one.
        var names by rememberSaveable { mutableStateOf(listOf(name)) }
        PlaylistsPage(PlaylistsPlace.InFolder(names), onFolderRenamed = { names = names + it })
    }
}

/** Which of the playlists a page lists. */
private sealed interface PlaylistsPlace {
    data object Shelves : PlaylistsPlace

    data class OnShelf(val shelf: PlaylistShelf) : PlaylistsPlace

    /** A folder, by every name it had since it was opened, the newest last. */
    data class InFolder(val names: List<String>) : PlaylistsPlace
}

@Composable
private fun PlaylistsPage(place: PlaylistsPlace, onFolderRenamed: (String) -> Unit = {}) {
    val navigator = LocalNavigator.current
    val viewModel: PlaylistsViewModel = hiltViewModel()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val layout by viewModel.layout.collectAsStateWithLifecycle()
    val isGrid = layout == ListLayout.GRID
    val columns = maxOf(2, LocalConfiguration.current.screenWidthDp / GRID_TILE_MIN_WIDTH_DP)
    val gridColumns = columns.takeIf { isGrid }
    val selection = rememberSelectionState()
    val sections = rememberSectionListState(viewModel.foldedShelves)
    // What a row's swipe carries out - the options sheet's own actions.
    val rowActions = rememberOptionsActions()

    var searchQuery by remember { mutableStateOf<String?>(null) }
    var isCreatingPlaylist by remember { mutableStateOf(false) }
    var renamingPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var isRenamingFolder by remember { mutableStateOf(false) }
    var isDeletingFolder by remember { mutableStateOf(false) }
    var isSortSheetOpen by remember { mutableStateOf(false) }
    var optionsTarget by remember { mutableStateOf<OptionsTarget.ForPlaylist?>(null) }

    val userPlaylists = playlists.filterItems { !it.isBuiltIn }
    val pinned = remember(userPlaylists) { userPlaylists.itemsOrEmpty.filter { it.isPinned } }
    val shelves = remember(userPlaylists) { shelvesOf(userPlaylists.itemsOrEmpty) }
    val folders = remember(userPlaylists) { foldersOf(userPlaylists.itemsOrEmpty) }
    val folder = (place as? PlaylistsPlace.InFolder)?.names?.asReversed()?.firstNotNullOfOrNull { name -> folders.find { it.name == name } }

    val placed: List<PlaylistsRow> = when (place) {
        PlaylistsPlace.Shelves -> remember(userPlaylists, folders) {
            folders + userPlaylists.itemsOrEmpty.map(PlaylistsRow::OfPlaylist)
        }
        is PlaylistsPlace.OnShelf -> shelves[place.shelf].orEmpty()
        is PlaylistsPlace.InFolder -> remember(folder) { folder?.playlists.orEmpty().map(PlaylistsRow::OfPlaylist) }
    }
    val visible = placed.searchedFor(searchQuery) { row ->
        when (row) {
            is PlaylistsRow.OfFolder -> listOf(row.name)
            is PlaylistsRow.OfPlaylist -> listOf(row.playlist.name)
        }
    }
    val rows = if (userPlaylists is LibraryContent.Loading) LibraryContent.Loading else LibraryContent.Ready(visible)
    val showsShelves = place == PlaylistsPlace.Shelves && searchQuery.isNullOrBlank()

    // A shelf or a folder is only while something is on it: with the last of it gone, so is its screen.
    if (place != PlaylistsPlace.Shelves && userPlaylists is LibraryContent.Ready && placed.isEmpty()) {
        LaunchedEffect(Unit) { navigator.close() }
    }
    LaunchedEffect(sections) { snapshotFlow { sections.collapsedKeys }.drop(1).collect(viewModel::setFoldedShelves) }

    SelectionOptionsHost(selection) { openSelectionOptions, _ ->
        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(
                title = when (place) {
                    PlaylistsPlace.Shelves -> stringResource(R.string.playlists_title)
                    is PlaylistsPlace.OnShelf -> stringResource(place.shelf.titleRes)
                    is PlaylistsPlace.InFolder -> folder?.name ?: place.names.last()
                },
                onNavigateBack = navigator::back,
                actions = buildList {
                    add(TopBarAction(label = stringResource(R.string.library_search), icon = SonaIcons.Search) { searchQuery = "" })
                    // Each shelf is sorted where it is listed whole.
                    if (place != PlaylistsPlace.Shelves) add(sortAction { isSortSheetOpen = true })
                    add(
                        if (isGrid) {
                            TopBarAction(stringResource(R.string.playlists_show_list), SonaIcons.ListLayout) { viewModel.setLayout(ListLayout.LIST) }
                        } else {
                            TopBarAction(stringResource(R.string.playlists_show_grid), SonaIcons.GridLayout) { viewModel.setLayout(ListLayout.GRID) }
                        },
                    )
                    if (folder != null) {
                        add(TopBarAction(stringResource(DesignR.string.action_rename), SonaIcons.DriveFileRenameOutline, staysInMenu = true) { isRenamingFolder = true })
                        add(TopBarAction(stringResource(R.string.playlists_delete_folder), SonaIcons.Delete, staysInMenu = true) { isDeletingFolder = true })
                    }
                },
                search = searchQuery?.let { current ->
                    TopBarSearch(
                        query = current,
                        onQueryChange = { searchQuery = it },
                        onClose = { searchQuery = null },
                    )
                },
                // Rename needs exactly one playlist to rename; pinning and deleting them are the selection's sheet's.
                selection = selection.toLibraryTopBarSelection(
                    listKeys = {
                        if (showsShelves) {
                            shownKeys(pinned, shelves, sections, gridColumns)
                        } else {
                            visible.mapNotNull { (it as? PlaylistsRow.OfPlaylist)?.playlist?.let(::selectionKeyOf) }
                        }
                    },
                    onMoreOptions = openSelectionOptions,
                    actions = buildList {
                        userPlaylists.itemsOrEmpty.filter { SelectionKey.Playlist(it.id) in selection.selectedKeys }.singleOrNull()?.let { playlist ->
                            add(
                                TopBarAction(label = stringResource(DesignR.string.action_rename), icon = SonaIcons.DriveFileRenameOutline) {
                                    renamingPlaylist = playlist
                                },
                            )
                        }
                    },
                ),
            )

            LibraryListContent(
                content = rows,
                skeleton = {
                    if (gridColumns != null) PlaylistGridSkeleton(gridColumns) else ListSkeletonRows(cover = CollectionCoverSize)
                },
                // A playlist exists whether or not the library has been scanned, so neither the
                // permission nor the scanning explanation can apply to this list being empty.
                hasPermission = true,
                isScanning = false,
                emptyTitle = stringResource(if (searchQuery == null) R.string.playlists_empty_title else R.string.playlists_none_found),
                emptyMessage = if (searchQuery == null) {
                    stringResource(R.string.playlists_empty_message)
                } else {
                    searchEmptyMessage(searchQuery)
                },
                modifier = Modifier.fillMaxSize(),
                // Only while not searching: a search that matches nothing is not a missing playlist.
                emptyAction = if (searchQuery == null) {
                    EmptyStateAction(label = stringResource(R.string.playlists_create), icon = SonaIcons.Add) { isCreatingPlaylist = true }
                } else {
                    null
                },
            ) { items ->
                val playlistRow: @Composable (PlaylistsRow, Color) -> Unit = { row, containerColor ->
                    // Every row swipes to play it whole - next, while something plays - or shuffle it: see [OptionsSwipe.PLAYBACK] -
                    // and holds still while a selection runs. A folder is only opened.
                    val swipeActions = when (row) {
                        is PlaylistsRow.OfPlaylist ->
                            rememberOptionsSwipeActions(OptionsSwipe.PLAYBACK, rowActions, OptionsTarget.ForPlaylist(row.playlist))
                        is PlaylistsRow.OfFolder -> null
                    }
                    CompositionLocalProvider(
                        LocalSwipeActions provides swipeActions.takeUnless { selection.isActive },
                    ) {
                        when (row) {
                            is PlaylistsRow.OfFolder -> PlaylistFolderRow(
                                name = row.name,
                                playlistCount = row.playlists.size,
                                selection = selection,
                                isCurrent = { playback.marks(row) },
                                isPlaying = { playback.isPlaying },
                                onClick = { navigator.go(PlaylistFolderScreen(row.name)) },
                                containerColor = containerColor,
                            )

                            is PlaylistsRow.OfPlaylist -> PlaylistRow(
                                playlist = row.playlist,
                                selection = selection,
                                isCurrent = { playback.marks(row) },
                                isPlaying = { playback.isPlaying },
                                onClick = { navigator.go(PlaylistDetailScreen(row.playlist.id)) },
                                onOpenOptions = { optionsTarget = OptionsTarget.ForPlaylist(row.playlist) },
                                showsPin = true,
                                containerColor = containerColor,
                            )
                        }
                    }
                }
                val playlistTile: @Composable (PlaylistsRow, Modifier) -> Unit = { row, modifier ->
                    when (row) {
                        is PlaylistsRow.OfFolder -> PlaylistTile(
                            title = row.name,
                            subtitle = playlistFolderLabel(row.playlists.size),
                            coverArtUris = emptyList(),
                            seed = 0,
                            isPinned = false,
                            selection = selection,
                            selectionKey = null,
                            isCurrent = { playback.marks(row) },
                            isPlaying = { playback.isPlaying },
                            onClick = { navigator.go(PlaylistFolderScreen(row.name)) },
                            onOpenOptions = null,
                            modifier = modifier,
                            isFolder = true,
                        )

                        is PlaylistsRow.OfPlaylist -> PlaylistTile(
                            title = row.playlist.title,
                            subtitle = row.playlist.infoLabel(),
                            coverArtUris = row.playlist.coverArtUris,
                            seed = row.playlist.coverSeed,
                            coverLayout = row.playlist.coverLayout,
                            isPinned = row.playlist.isPinned,
                            selection = selection,
                            selectionKey = selectionKeyOf(row.playlist),
                            isCurrent = { playback.marks(row) },
                            isPlaying = { playback.isPlaying },
                            onClick = { navigator.go(PlaylistDetailScreen(row.playlist.id)) },
                            onOpenOptions = { optionsTarget = OptionsTarget.ForPlaylist(row.playlist) },
                            modifier = modifier,
                        )
                    }
                }
                Crossfade(targetState = showsShelves, animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(), label = "playlists") { isShelved ->
                    if (isShelved) {
                        PlaylistShelvesList(
                            pinned = pinned,
                            shelves = shelves,
                            sections = sections,
                            columns = columns,
                            isGrid = isGrid,
                            selection = selection,
                            onSeeAll = { shelf -> navigator.go(PlaylistShelfScreen(shelf)) },
                            pinnedTile = { playlist, modifier ->
                                PinnedPlaylistTile(
                                    playlist = playlist,
                                    selection = selection,
                                    isCurrent = { playback.marks(playlist) },
                                    isPlaying = { playback.isPlaying },
                                    onClick = { navigator.go(PlaylistDetailScreen(playlist.id)) },
                                    modifier = modifier,
                                )
                            },
                            row = playlistRow,
                            tile = playlistTile,
                        )
                    } else {
                        PlaylistList(
                            items = items,
                            // What a search of them all finds is of every kind: one list, whatever each shelf is laid out as.
                            gridColumns = gridColumns.takeIf { place != PlaylistsPlace.Shelves },
                            selection = selection,
                            playback = { playback },
                            viewModel = viewModel,
                            // Dragged into order in its whole: a search has narrowed it.
                            canReorder = place != PlaylistsPlace.Shelves && searchQuery == null,
                            row = { row -> playlistRow(row, MaterialTheme.colorScheme.surface) },
                            tile = playlistTile,
                        )
                    }
                }
            }
        }
    }

    if (place == PlaylistsPlace.Shelves || (place as? PlaylistsPlace.OnShelf)?.shelf == PlaylistShelf.MADE) {
        SonaExtendedFloatingActionButtons(
            listOf(
                ExtendedFloatingActionButtonContent(
                    label = stringResource(R.string.playlists_new),
                    icon = SonaIcons.Add,
                    onClick = { isCreatingPlaylist = true },
                    isPrimary = true,
                    // With no playlist at all, the empty list offers it itself.
                    isVisible = searchQuery == null && !selection.isActive && placed.isNotEmpty(),
                ),
            ),
        )
    }

    if (isCreatingPlaylist) {
        NewPlaylistFlow(onFinished = { isCreatingPlaylist = false })
    }

    renamingPlaylist?.let { playlist ->
        PlaylistNameDialog(
            dialogTitle = stringResource(R.string.playlists_rename_title),
            confirmLabel = stringResource(DesignR.string.action_rename),
            initialName = playlist.name,
            // Its own name is not "taken" by anything else, so renaming without changing it
            // is allowed rather than reported as a clash.
            takenNames = playlists.itemsOrEmpty.map { it.name } - playlist.name,
            onDismiss = { renamingPlaylist = null },
            onConfirm = { name ->
                viewModel.renamePlaylist(playlist.id, name)
                renamingPlaylist = null
                selection.clear()
            },
        )
    }

    if (isRenamingFolder && folder != null) {
        FolderNameDialog(
            title = stringResource(R.string.playlists_rename_folder),
            confirmLabel = stringResource(DesignR.string.action_rename),
            initialName = folder.name,
            takenNames = folders.map { it.name } - folder.name,
            onDismiss = { isRenamingFolder = false },
            onConfirm = { name ->
                onFolderRenamed(name)
                viewModel.renameFolder(folder.name, name)
                isRenamingFolder = false
            },
        )
    }

    if (isDeletingFolder && folder != null) {
        DeleteFolderDialog(
            name = folder.name,
            onDismiss = { isDeletingFolder = false },
            onDelete = { onFinished -> viewModel.deleteFolder(folder.playlists.map { it.id }, onFinished) },
        )
    }

    if (isSortSheetOpen) {
        SortSheet(sort = viewModel.sort, onDismiss = { isSortSheetOpen = false })
    }

    optionsTarget?.let { target ->
        OptionsSheet(target = target, onDismissRequest = { optionsTarget = null })
    }

    OptionsFollowUps(actions = rowActions)
}

/** The playlists of one shelf, one folder or one search: a row each - or, with [gridColumns], a tile. */
@Composable
private fun PlaylistList(
    items: List<PlaylistsRow>,
    gridColumns: Int?,
    selection: SelectionState,
    playback: () -> LibraryPlayback,
    viewModel: PlaylistsViewModel,
    canReorder: Boolean,
    row: @Composable (PlaylistsRow) -> Unit,
    tile: @Composable (PlaylistsRow, Modifier) -> Unit,
) {
    val listState = rememberLazyListState()
    val playlistSections by viewModel.playlistSections.collectAsStateWithLifecycle()
    val selectableKeys = remember(items) {
        items.mapNotNull { (it as? PlaylistsRow.OfPlaylist)?.playlist?.let(::selectionKeyOf) }
    }
    val dragSelection = rememberDragSelection(selection, listState, selectableKeys)
    // A grid's list holds a row of tiles at each index; a list, one playlist.
    val perIndex = gridColumns ?: 1
    val playingRow = remember(items, perIndex) {
        derivedStateOf {
            items.indexOfFirst { playback().marks(it) }
                .takeIf { it >= 0 }
                ?.let { index -> PlayingRow(index / perIndex, playback().isPlaying) }
        }
    }
    // A grid's rows are no single playlists.
    val reorderableRows = if (canReorder && gridColumns == null && selection.isActive) {
        rememberReorderableRows(
            items = items.filterIsInstance<PlaylistsRow.OfPlaylist>(),
            key = { it.key },
            listState = listState,
            // As the list orders them: the pinned, then the rest - each moved only among its own.
            groupOf = { it.playlist.isPinned },
        ) { reordered ->
            // The order kept is every playlist's: those elsewhere keep their places in it.
            viewModel.arrange(reordered.map { it.playlist.id })
        }
    } else {
        null
    }
    FastScroller(
        listState = listState,
        modifier = Modifier.fillMaxSize(),
        // Folders have no section of their own: they stand in the one of the playlist under them.
        sectionAt = { index ->
            items.asSequence().drop(index * perIndex)
                .firstNotNullOfOrNull { (it as? PlaylistsRow.OfPlaylist)?.playlist?.id }
                ?.let(playlistSections)
        },
        playingRow = { playingRow.value },
    ) { overscrollEffect ->
        // A long press selects one tile at a time: dragging across them selects in a list's rows only.
        CompositionLocalProvider(LocalDragSelection provides dragSelection.takeIf { gridColumns == null }) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (gridColumns == null) Modifier.dragSelection(dragSelection) else Modifier),
                contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
                overscrollEffect = overscrollEffect,
            ) {
                when {
                    gridColumns != null -> itemsIndexed(items.chunked(gridColumns), key = { _, tiles -> tiles.first().key }) { index, tiles ->
                        PlaylistTileRow(tiles, gridColumns, Modifier.revealedRow(index), tile)
                    }

                    reorderableRows != null -> {
                        items.filterNot { it is PlaylistsRow.OfPlaylist }.forEach { fixed ->
                            item(key = fixed.key) { row(fixed) }
                        }
                        reorderableRows(reorderableRows, { it.key }) { playlist -> row(playlist) }
                    }

                    else -> itemsIndexed(items, key = { _, playlist -> playlist.key }) { index, playlist ->
                        Box(Modifier.revealedRow(index)) { row(playlist) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistGridSkeleton(columns: Int) {
    val tone = MaterialTheme.colorScheme.surfaceContainerHigh
    Column(Modifier.clearAndSetSemantics { }.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding - GridTilePadding)) {
        repeat(2) { index ->
            Row(Modifier.revealedRow(index)) {
                repeat(columns) {
                    Column(Modifier.weight(1f).padding(GridTilePadding)) {
                        Spacer(Modifier.fillMaxWidth().aspectRatio(1f).background(tone, MaterialTheme.shapes.medium))
                        Spacer(Modifier.padding(top = GridTilePadding).fillMaxWidth(0.8f).height(14.dp).background(tone, MaterialTheme.shapes.small))
                        Spacer(Modifier.padding(top = GridTilePadding).fillMaxWidth(0.6f).height(12.dp).background(tone, MaterialTheme.shapes.small))
                    }
                }
            }
        }
    }
}
