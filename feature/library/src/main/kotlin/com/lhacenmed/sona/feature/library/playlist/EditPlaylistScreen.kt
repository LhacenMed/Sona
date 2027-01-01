package com.lhacenmed.sona.feature.library.playlist

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.playlist.coverArtUris
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaPlaylistCover
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.SonaTrackRow
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.TopBarSearch
import com.lhacenmed.sona.core.designsystem.component.section.rememberSectionListState
import com.lhacenmed.sona.core.designsystem.component.section.section
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.collageLayout
import com.lhacenmed.sona.core.model.collageSeed
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.LibraryListContent
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.isPlaylistNameTaken
import com.lhacenmed.sona.feature.library.options.OptionsAction
import com.lhacenmed.sona.feature.library.options.label
import com.lhacenmed.sona.feature.library.searchEmptyMessage
import com.lhacenmed.sona.feature.library.searchedFor
import androidx.compose.foundation.text.input.TextFieldLineLimits
import com.lhacenmed.sona.core.designsystem.component.rememberSyncedTextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization

/**
 * Editing the playlist [playlistId]: its name and its cover, previewed as they are changed and saved
 * together - back leaves both as they were.
 *
 * The cover is one item's - its first or last track in its current sort, followed as that changes, or one track from anywhere in
 * the library - several of its own as one, or a photo: see [PlaylistCoverChoices]. Favorites takes a cover like any other
 * playlist, but keeps its name.
 */
data class EditPlaylistScreen(val playlistId: Long) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val context = LocalContext.current
        val viewModel = hiltViewModel<EditPlaylistViewModel, EditPlaylistViewModel.Factory>(
            creationCallback = { factory -> factory.create(playlistId) },
        )
        val playlist by viewModel.playlist.collectAsStateWithLifecycle()
        val takenNames by viewModel.takenNames.collectAsStateWithLifecycle()
        val playlistTracks by viewModel.playlistTracks.collectAsStateWithLifecycle()
        val playlistCovers by viewModel.playlistCovers.collectAsStateWithLifecycle()
        val tracksById by viewModel.tracksById.collectAsStateWithLifecycle()
        var isChoosingTrack by rememberSaveable { mutableStateOf(false) }
        var isPickingCovers by rememberSaveable { mutableStateOf(false) }
        var isSaving by remember { mutableStateOf(false) }

        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) viewModel.chooseImage(uri.toString())
        }

        if (isChoosingTrack) {
            val libraryTracks by viewModel.libraryTracks.collectAsStateWithLifecycle()
            CoverTrackChooser(
                playlistTracks = playlistTracks,
                libraryTracks = libraryTracks,
                onTrackChosen = { track ->
                    viewModel.chooseTrack(track)
                    isChoosingTrack = false
                },
                onBack = { isChoosingTrack = false },
            )
            return
        }

        val saved = playlist
        val isRenamable = saved?.isBuiltIn == false
        val isNameTaken = isPlaylistNameTaken(viewModel.name, takenNames)
        val canSave = viewModel.isDraftReady && saved != null && !isSaving &&
            viewModel.name.isNotBlank() && !isNameTaken &&
            (viewModel.name.trim() != saved.name || viewModel.cover != saved.cover)

        val chosenTrack = viewModel.chosenTrackId?.let(tracksById::get)
        fun coverArtUrisOf(cover: PlaylistCover) =
            cover.coverArtUris(playlistId, playlistCovers.values, playlistTracks, chosenTrack?.coverArtUri, playlistCovers)

        if (isPickingCovers && viewModel.isDraftReady && playlistCovers.isNotEmpty()) {
            val idOf = playlistCovers.entries.associate { (id, uri) -> uri to id }
            PlaylistCoverPicker(
                covers = playlistCovers,
                titleOf = { tracksById[it]?.title.orEmpty() },
                initial = coverArtUrisOf(viewModel.collage).take(viewModel.collage.layout.coversShown(playlistCovers.size)).mapNotNull(idOf::get),
                onPicked = { trackIds ->
                    viewModel.selectCover(viewModel.collage.copy(trackIds = trackIds))
                    isPickingCovers = false
                },
                onBack = { isPickingCovers = false },
            )
            return
        }

        Column(modifier = Modifier.fillMaxSize()) {
            SonaTopAppBar(
                title = OptionsAction.EDIT.label,
                onNavigateBack = navigator::back,
                actions = listOf(
                    TopBarAction(label = stringResource(DesignR.string.settings_dialog_save), icon = SonaIcons.Check, enabled = canSave) {
                        isSaving = true
                        viewModel.save { succeeded ->
                            isSaving = false
                            if (succeeded) navigator.close() else context.toast(context.getString(R.string.edit_playlist_save_failed))
                        }
                    },
                ),
            )
            if (!viewModel.isDraftReady) return@Column

            val scrollState = rememberScrollState()
            // Above the keyboard, so the field it opens for is scrolled into view rather than the window slid.
            FastScroller(scrollState, Modifier.fillMaxSize().imePadding()) { overscrollEffect ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState, overscrollEffect = overscrollEffect)
                        .padding(bottom = LocalBottomContentPadding.current),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SonaPlaylistCover(
                        coverArtUris = coverArtUrisOf(viewModel.cover),
                        seed = viewModel.cover.collageSeed(playlistId),
                        layout = viewModel.cover.collageLayout,
                        size = CoverArtDefaults.DetailHeaderSize,
                        cornerRadius = CoverArtDefaults.DetailHeaderCornerRadius,
                        modifier = Modifier.padding(16.dp),
                    )
                    OutlinedTextField(
                        state = rememberSyncedTextFieldState(if (isRenamable) viewModel.name else saved?.title.orEmpty(), viewModel::rename),
                        label = { Text(stringResource(R.string.edit_playlist_name)) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        enabled = isRenamable,
                        isError = isNameTaken,
                        supportingText = when {
                            !isRenamable -> ({ Text(stringResource(R.string.edit_playlist_name_fixed, saved?.title.orEmpty())) })
                            isNameTaken -> ({ Text(stringResource(R.string.playlist_name_taken)) })
                            else -> null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
                    )
                    val pickImage = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    PlaylistCoverChoices(
                        cover = viewModel.cover,
                        collage = viewModel.collage,
                        playlistId = playlistId,
                        coverCount = playlistCovers.size,
                        coverArtUrisOf = ::coverArtUrisOf,
                        firstTitle = playlistTracks.firstOrNull()?.title,
                        lastTitle = playlistTracks.lastOrNull()?.title,
                        chosenTrack = chosenTrack,
                        onKind = { kind -> if (kind == PlaylistCoverKind.PHOTO && viewModel.chosenImageUri == null) pickImage() else viewModel.selectKind(kind) },
                        onSelect = viewModel::selectCover,
                        onChooseTrack = { isChoosingTrack = true },
                        onShuffle = viewModel::shuffleCollage,
                        onPickCovers = { isPickingCovers = true },
                        onPickImage = pickImage,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Choosing the one track whose cover the playlist takes: its own tracks first, then the whole library,
 * both narrowed by a search. Back closes the search first, then the chooser.
 */
@Composable
private fun CoverTrackChooser(
    playlistTracks: List<Track>,
    libraryTracks: LibraryContent<Track>,
    onTrackChosen: (Track) -> Unit,
    onBack: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val sections = rememberSectionListState()
    BackHandler(onBack = onBack)

    Column(modifier = Modifier.fillMaxSize()) {
        SonaTopAppBar(
            title = stringResource(R.string.edit_playlist_choose_track),
            onNavigateBack = onBack,
            actions = listOf(TopBarAction(label = stringResource(R.string.library_search), icon = SonaIcons.Search) { searchQuery = "" }),
            search = searchQuery?.let { query ->
                TopBarSearch(query = query, onQueryChange = { searchQuery = it }, onClose = { searchQuery = null })
            },
        )
        val visiblePlaylistTracks = playlistTracks.searchedFor(searchQuery) { listOf(it.title, it.artist, it.album) }
        LibraryListContent(
            content = libraryTracks.searchedFor(searchQuery) { listOf(it.title, it.artist, it.album) },
            // Reached from a playlist, so the library has already loaded and been permitted.
            hasPermission = true,
            isScanning = false,
            emptyTitle = stringResource(R.string.library_no_tracks_found),
            emptyMessage = searchEmptyMessage(searchQuery),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { visibleLibraryTracks ->
            // Read here, for the list's builder, which runs outside composition.
            val inPlaylistTitle = stringResource(R.string.edit_playlist_in_playlist)
            val allTracksTitle = stringResource(R.string.edit_playlist_all_tracks)
            FastScroller(listState = listState, modifier = Modifier.fillMaxSize()) { overscrollEffect ->
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
                    overscrollEffect = overscrollEffect,
                ) {
                    val libraryRows: LazyListScope.() -> Unit = {
                        items(items = visibleLibraryTracks, key = { "library-${it.id}" }) { track ->
                            CoverTrackRow(track = track, onClick = { onTrackChosen(track) })
                        }
                    }
                    // Sectioned only while the playlist has tracks to show: the library alone needs no heading.
                    if (visiblePlaylistTracks.isNotEmpty()) {
                        section(key = "playlist", title = inPlaylistTitle, state = sections) {
                            items(items = visiblePlaylistTracks, key = { "playlist-${it.id}" }) { track ->
                                CoverTrackRow(track = track, onClick = { onTrackChosen(track) })
                            }
                        }
                        section(key = "library", title = allTracksTitle, state = sections, hasDividerAbove = true, content = libraryRows)
                    } else {
                        libraryRows()
                    }
                }
            }
        }
    }
}

/** A track to choose: the library's own row, with nothing to select, play or open options for. */
@Composable
private fun CoverTrackRow(track: Track, onClick: () -> Unit) {
    SonaTrackRow(
        track = track,
        isCurrent = { false },
        isPlaying = { false },
        selection = null,
        selectionKey = null,
        onClick = onClick,
        onOpenOptions = null,
    )
}
