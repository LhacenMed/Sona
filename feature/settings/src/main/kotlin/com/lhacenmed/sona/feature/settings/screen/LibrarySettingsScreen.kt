package com.lhacenmed.sona.feature.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.datastore.CoverMode
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaConfirmationDialog
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsActionItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsChoiceItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsList
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsNavigationItem
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsNote
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSection
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSectionDivider
import com.lhacenmed.sona.core.designsystem.component.settings.SettingsSwitchItem
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.FolderView
import com.lhacenmed.sona.core.model.sort.SortDirection
import com.lhacenmed.sona.core.model.sort.SortScope
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.R as LibraryR
import com.lhacenmed.sona.feature.library.cleanup.CleanUpScreen
import com.lhacenmed.sona.feature.library.tabs.LibraryTabsScreen
import com.lhacenmed.sona.feature.settings.R
import com.lhacenmed.sona.feature.settings.manage.ExcludedFoldersScreen
import com.lhacenmed.sona.feature.settings.storage.DeleteUnfinishedDownloadsDialog
import com.lhacenmed.sona.feature.settings.storage.SpaceUsedDialog
import com.lhacenmed.sona.feature.settings.storage.StorageViewModel
import com.lhacenmed.sona.feature.settings.storage.sizeOf
import com.lhacenmed.sona.feature.tageditor.autotag.AutoTagScreen

/**
 * The library, songs and videos alike: where it is read from and when, how its tabs list it, what a tapped song plays among,
 * how its tags are read and its lists sorted, its covers, and the room it takes.
 */
data object LibrarySettingsScreen : Screen {
    override val titleRes: Int get() = R.string.library_settings_title

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val context = LocalContext.current
        val viewModel: ContentSettingsViewModel = hiltViewModel()
        val behaviorViewModel: BehaviorSettingsViewModel = hiltViewModel()
        val storageViewModel: StorageViewModel = hiltViewModel()
        val intelligentSortingEnabled by viewModel.intelligentSortingEnabled.collectAsStateWithLifecycle()
        val hidesRecordings by viewModel.hidesRecordings.collectAsStateWithLifecycle()
        val separateArtists by viewModel.separateArtists.collectAsStateWithLifecycle()
        val folderView by viewModel.folderView.collectAsStateWithLifecycle()
        val coverMode by viewModel.coverMode.collectAsStateWithLifecycle()
        val forceSquareCovers by viewModel.forceSquareCovers.collectAsStateWithLifecycle()
        val newTracksDirection by viewModel.newTracksDirection.collectAsStateWithLifecycle()
        val defaultSortScope by viewModel.defaultSortScope.collectAsStateWithLifecycle()
        val hidesCollaborators by viewModel.hidesCollaborators.collectAsStateWithLifecycle()
        val automaticReloading by viewModel.automaticReloading.collectAsStateWithLifecycle()
        val showsArtistPictures by viewModel.showsArtistPictures.collectAsStateWithLifecycle()
        val playsShownList by viewModel.playsShownList.collectAsStateWithLifecycle()
        val detailPlaysAll by viewModel.detailPlaysAll.collectAsStateWithLifecycle()
        val pullToRefreshEnabled by behaviorViewModel.pullToRefreshEnabled.collectAsStateWithLifecycle()
        val storageUse by storageViewModel.use.collectAsStateWithLifecycle()
        val unfinishedDownloads by storageViewModel.unfinishedDownloads.collectAsStateWithLifecycle()
        val isScanning by storageViewModel.isScanning.collectAsStateWithLifecycle()
        var showResetSortingDialog by rememberSaveable { mutableStateOf(false) }
        var showClearImageCacheDialog by rememberSaveable { mutableStateOf(false) }
        var showSpaceUsedDialog by rememberSaveable { mutableStateOf(false) }
        var showDeleteUnfinishedDialog by rememberSaveable { mutableStateOf(false) }

        SettingsList {
            SettingsSection(stringResource(R.string.library_scanning_section)) {
                SettingsSwitchItem(
                    title = stringResource(R.string.automatic_reloading_title),
                    summary = stringResource(R.string.automatic_reloading_summary),
                    checked = automaticReloading,
                    onCheckedChange = viewModel::setAutomaticReloading,
                    icon = SonaIcons.Sync,
                )
                SettingsActionItem(
                    title = stringResource(R.string.storage_rescan_title),
                    summary = stringResource(if (isScanning) R.string.storage_rescanning else R.string.storage_rescan_summary),
                    onClick = storageViewModel::rescan,
                    enabled = !isScanning,
                    icon = SonaIcons.Refresh,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.pull_to_refresh_title),
                    summary = stringResource(R.string.pull_to_refresh_summary),
                    checked = pullToRefreshEnabled,
                    onCheckedChange = behaviorViewModel::setPullToRefreshEnabled,
                    icon = SonaIcons.ArrowDownward,
                )
                SettingsSwitchItem(
                    title = stringResource(LibraryR.string.library_hide_recordings),
                    summary = stringResource(LibraryR.string.library_hide_recordings_summary),
                    checked = hidesRecordings,
                    onCheckedChange = viewModel::setHidesRecordings,
                    icon = SonaIcons.Recording,
                )
                SettingsNavigationItem(
                    title = stringResource(R.string.excluded_folders_title),
                    summary = stringResource(R.string.excluded_folders_summary),
                    onClick = { navigator.go(ExcludedFoldersScreen) },
                    icon = SonaIcons.Folder,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.library_tabs_section)) {
                SettingsNavigationItem(
                    title = stringResource(LibraryR.string.library_tabs_title),
                    summary = stringResource(R.string.library_tabs_summary),
                    onClick = { navigator.go(LibraryTabsScreen) },
                    icon = SonaIcons.Tab,
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.folder_view_title),
                    // In FolderView's order, so an option's index is its view.
                    options = listOf(
                        stringResource(R.string.folder_view_separate),
                        stringResource(R.string.folder_view_grouped),
                    ),
                    selectedIndex = folderView.ordinal,
                    onSelect = { viewModel.setFolderView(FolderView.entries[it]) },
                    icon = SonaIcons.FolderOpen,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.library_playing_section)) {
                SettingsChoiceItem(
                    title = stringResource(R.string.play_from_library_title),
                    options = listOf(stringResource(R.string.play_from_all_tracks), stringResource(R.string.play_from_shown_list)),
                    selectedIndex = if (playsShownList) 1 else 0,
                    onSelect = { viewModel.setPlaysShownList(it == 1) },
                    icon = SonaIcons.Search,
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.play_from_details_title),
                    options = listOf(stringResource(R.string.play_from_shown_item), stringResource(R.string.play_from_all_tracks)),
                    selectedIndex = if (detailPlaysAll) 1 else 0,
                    onSelect = { viewModel.setDetailPlaysAll(it == 1) },
                    icon = SonaIcons.Album,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.content_tags_section)) {
                SettingsNavigationItem(
                    title = stringResource(R.string.auto_tag_title),
                    summary = stringResource(R.string.auto_tag_summary),
                    onClick = { navigator.go(AutoTagScreen()) },
                    icon = SonaIcons.AutoFixHigh,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.separate_artists_title),
                    summary = stringResource(R.string.separate_artists_summary),
                    checked = separateArtists,
                    onCheckedChange = viewModel::setSeparateArtists,
                    icon = SonaIcons.Group,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.intelligent_sorting_title),
                    summary = stringResource(R.string.intelligent_sorting_summary),
                    checked = intelligentSortingEnabled,
                    onCheckedChange = viewModel::setIntelligentSortingEnabled,
                    icon = SonaIcons.Sort,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.hide_collaborators_title),
                    summary = stringResource(R.string.hide_collaborators_summary),
                    checked = hidesCollaborators,
                    onCheckedChange = viewModel::setHidesCollaborators,
                    icon = SonaIcons.Artist,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.content_sorting_section)) {
                SettingsChoiceItem(
                    title = stringResource(R.string.sort_new_tracks_title),
                    // In SortDirection's order, so an option's index is its direction.
                    options = listOf(
                        stringResource(DesignR.string.sort_new_tracks_bottom),
                        stringResource(DesignR.string.sort_new_tracks_top),
                    ),
                    selectedIndex = newTracksDirection.ordinal,
                    onSelect = { viewModel.setNewTracksDirection(SortDirection.entries[it]) },
                    icon = SonaIcons.FormatListNumbered,
                )
                SettingsChoiceItem(
                    title = stringResource(R.string.sort_default_scope_title),
                    // In SortScope's order, so an option's index is its scope.
                    options = listOf(
                        stringResource(R.string.sort_default_scope_this_list),
                        stringResource(R.string.sort_default_scope_all_lists),
                    ),
                    selectedIndex = defaultSortScope.ordinal,
                    onSelect = { viewModel.setDefaultSortScope(SortScope.entries[it]) },
                    icon = SonaIcons.Sort,
                )
                SettingsActionItem(
                    title = stringResource(R.string.sort_reset_title),
                    summary = stringResource(R.string.sort_reset_summary),
                    onClick = { showResetSortingDialog = true },
                    icon = SonaIcons.RestartAlt,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.library_covers_section)) {
                SettingsChoiceItem(
                    title = stringResource(R.string.album_covers_title),
                    // In CoverMode's order, which is Auxio's, so an option's index is its mode.
                    options = listOf(
                        stringResource(R.string.album_covers_off),
                        stringResource(R.string.album_covers_save_space),
                        stringResource(R.string.album_covers_balanced),
                        stringResource(R.string.album_covers_high),
                        stringResource(R.string.album_covers_as_is),
                    ),
                    selectedIndex = coverMode.ordinal,
                    onSelect = { viewModel.setCoverMode(CoverMode.entries[it]) },
                    icon = SonaIcons.Image,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.force_square_covers_title),
                    summary = stringResource(R.string.force_square_covers_summary),
                    checked = forceSquareCovers,
                    onCheckedChange = viewModel::setForceSquareCovers,
                    icon = SonaIcons.AspectCrop,
                )
                SettingsSwitchItem(
                    title = stringResource(R.string.artist_pictures_title),
                    summary = stringResource(R.string.artist_pictures_summary),
                    checked = showsArtistPictures,
                    onCheckedChange = viewModel::setShowsArtistPictures,
                    icon = SonaIcons.Artist,
                )
            }

            SettingsSectionDivider()

            SettingsSection(stringResource(R.string.library_storage_section)) {
                SettingsNavigationItem(
                    title = stringResource(LibraryR.string.clean_up_title),
                    summary = stringResource(R.string.clean_up_summary),
                    onClick = { navigator.go(CleanUpScreen) },
                    icon = SonaIcons.CleanUp,
                )
                SettingsNavigationItem(
                    title = stringResource(R.string.storage_used_title),
                    summary = storageUse?.let { context.sizeOf(it.totalBytes) }.orEmpty(),
                    onClick = { showSpaceUsedDialog = true },
                    icon = SonaIcons.Storage,
                    enabled = storageUse != null,
                )
                if (unfinishedDownloads.isNotEmpty()) {
                    SettingsActionItem(
                        title = stringResource(R.string.storage_delete_unfinished_title),
                        summary = pluralStringResource(
                            R.plurals.storage_unfinished_summary,
                            unfinishedDownloads.size,
                            unfinishedDownloads.size,
                            context.sizeOf(unfinishedDownloads.sumOf { it.bytes }),
                        ),
                        onClick = { showDeleteUnfinishedDialog = true },
                        icon = SonaIcons.Downloading,
                    )
                }
                SettingsActionItem(
                    title = stringResource(R.string.storage_clear_image_cache_title),
                    summary = stringResource(R.string.storage_clear_image_cache_summary),
                    onClick = { showClearImageCacheDialog = true },
                    icon = SonaIcons.DeleteSweep,
                )
                SettingsNote(stringResource(R.string.storage_note))
            }
        }

        if (showResetSortingDialog) {
            SonaConfirmationDialog(
                title = stringResource(R.string.sort_reset_title),
                icon = SonaIcons.RestartAlt,
                message = stringResource(R.string.sort_reset_confirm),
                confirmLabel = stringResource(DesignR.string.dialog_reset),
                successMessage = stringResource(R.string.sort_reset_done),
                failureMessage = stringResource(R.string.sort_reset_failed),
                onDismiss = { showResetSortingDialog = false },
                operation = viewModel::resetSorting,
            )
        }

        if (showSpaceUsedDialog) storageUse?.let { SpaceUsedDialog(it, onDismiss = { showSpaceUsedDialog = false }) }

        if (showDeleteUnfinishedDialog) {
            DeleteUnfinishedDownloadsDialog(
                downloads = unfinishedDownloads,
                onDelete = { ids ->
                    showDeleteUnfinishedDialog = false
                    storageViewModel.deleteUnfinishedDownloads(ids) { succeeded ->
                        context.toast(if (succeeded) R.string.storage_delete_unfinished_done else R.string.storage_delete_unfinished_failed)
                    }
                },
                onDismiss = { showDeleteUnfinishedDialog = false },
            )
        }

        if (showClearImageCacheDialog) {
            SonaConfirmationDialog(
                title = stringResource(R.string.storage_clear_image_cache_title),
                icon = SonaIcons.DeleteSweep,
                message = stringResource(R.string.storage_clear_image_cache_confirm),
                confirmLabel = stringResource(DesignR.string.action_clear),
                successMessage = stringResource(R.string.storage_clear_image_cache_done),
                failureMessage = stringResource(R.string.storage_clear_image_cache_failed),
                onDismiss = { showClearImageCacheDialog = false },
                operation = storageViewModel::clearImageCache,
            )
        }
    }
}
