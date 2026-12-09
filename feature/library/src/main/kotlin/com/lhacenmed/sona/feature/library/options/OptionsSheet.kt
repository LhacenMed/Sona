package com.lhacenmed.sona.feature.library.options

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.cover.rankedCoverArtUris
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.FavoriteToggle
import com.lhacenmed.sona.core.designsystem.component.SonaAlbumCover
import com.lhacenmed.sona.core.designsystem.component.SonaArtistCover
import com.lhacenmed.sona.core.designsystem.component.SonaCoverArt
import com.lhacenmed.sona.core.designsystem.component.SonaFolderCover
import com.lhacenmed.sona.core.designsystem.component.SonaGenreCover
import com.lhacenmed.sona.core.designsystem.component.SonaPlaylistCover
import com.lhacenmed.sona.core.designsystem.component.SonaSelectionCover
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaBottomSheet
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaOptionRow
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.core.designsystem.component.sheet.SonaOptionsSheetHeader
import com.lhacenmed.sona.feature.library.favorite.favoriteItems

/**
 * The sheet every song, album, artist, genre, folder and playlist opens for its overflow button - Auxio's
 * menu bottom sheet: the entity's cover over its type, name and a line of detail, with its heart at the end
 * wherever it can be favorited - see [favoriteItems] - then [target]'s actions in order, each disabled exactly where
 * [disabledActions] says. The heart flips in place, leaving the sheet open, and In shuffle turns
 * the list to its own choices, back again from their first row.
 *
 * What each action does is [OptionsActions]'s, shared with a collection's own menu. An action that opens
 * a dialog or a file picker takes the sheet out of sight without dismissing it, so the follow-up still
 * has somewhere to report to; the sheet is dismissed once that ends. Any other action slides it away.
 *
 * [hiddenActions] are left out, offered elsewhere already - a selection's, on its bar. [onCollectionDeleted] hears
 * [target] deleted - how the screen showing it leaves.
 *
 * [onActionDone] hears of an action once it has been done - at once for most, and for one with a follow-up once
 * that is confirmed - how a selection's sheet ends the selection, as Auxio's does for every one of its actions,
 * while a follow-up dismissed leaves every row picked.
 */
@Composable
fun OptionsSheet(
    target: OptionsTarget,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onActionDone: () -> Unit = {},
    hiddenActions: Set<OptionsAction> = emptySet(),
    onCollectionDeleted: () -> Unit = {},
) {
    val actions = rememberOptionsActions()
    val disabledActions = target.disabledActions()
    val favorites by actions.viewModel.favorites.collectAsStateWithLifecycle()
    val offersAddToPrivate by actions.viewModel.offersAddToPrivate.collectAsStateWithLifecycle()
    val watchedVideoIds by actions.viewModel.watchedVideoIds.collectAsStateWithLifecycle()
    val keptOutOfShuffle by actions.viewModel.keptOutOfShuffle.collectAsStateWithLifecycle()
    // A collection's are read from its tracks, its sheet open meanwhile: Mark as watched joins it once they are known.
    val videoIds by produceState(target.videoIds, target) { value = actions.viewModel.videoIdsOf(target) }
    val favoriteItems = remember(target) { target.favoriteItems() }
    var isShuffleChoices by rememberSaveable(target) { mutableStateOf(false) }

    if (!actions.isFollowingUp) {
        SonaBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            header = {
                SonaOptionsSheetHeader(
                    cover = { OptionsSheetCover(target) },
                    type = target.typeLabel(),
                    name = target.name(),
                    info = target.infoLine(),
                    onRename = { actions.rename(target) }.takeIf { target.isRenamable },
                    favorite = favoriteItems?.let { items ->
                        val isFavorite = favorites.containsAll(items)
                        FavoriteToggle(isFavorite) {
                            onActionDone()
                            actions.viewModel.setFavorite(items, !isFavorite)
                        }
                    },
                )
            },
        ) {
            val perform = { action: OptionsAction ->
                if (action == OptionsAction.IN_SHUFFLE) {
                    isShuffleChoices = true
                } else {
                    actions.perform(target, action)
                    if (!actions.isFollowingUp) {
                        onActionDone()
                        dismiss()
                    }
                }
            }
            val isKeptOut = (target as? OptionsTarget.ForTrack)?.track?.id in keptOutOfShuffle
            if (isShuffleChoices) {
                SonaOptionRow(label = stringResource(R.string.options_in_shuffle), icon = SonaIcons.ArrowBack, onClick = { isShuffleChoices = false })
                shuffleChoices(isKeptOut).forEach { action -> SonaOptionRow(label = action.label, icon = action.icon, onClick = { perform(action) }) }
            } else {
                target.actions(offersAddToPrivate, videoIds, watchedVideoIds, hiddenActions).forEach { action ->
                    SonaOptionRow(
                        label = action.label,
                        icon = action.icon,
                        enabled = action !in disabledActions,
                        // How shuffle plays it, where that is not as usual.
                        detail = stringResource(R.string.options_keep_out_of_shuffle).takeIf { action == OptionsAction.IN_SHUFFLE && isKeptOut },
                        onClick = { perform(action) },
                    )
                }
            }
        }
    }

    OptionsFollowUps(actions = actions, onFinished = onDismissRequest, onActionDone = onActionDone, onCollectionDeleted = onCollectionDeleted)
}

@Composable
private fun OptionsSheetCover(target: OptionsTarget) {
    val size = CoverArtDefaults.OptionsHeaderSize
    when (target) {
        is OptionsTarget.ForTrack -> SonaCoverArt(
            coverArtUri = target.track.coverArtUri,
            contentDescription = null,
            size = size,
        )

        is OptionsTarget.ForAlbum -> SonaAlbumCover(coverArtUri = target.album.coverArtUri, size = size)

        is OptionsTarget.ForArtist -> SonaArtistCover(
            coverArtUris = target.artist.coverArtUris,
            seed = target.artist.id.hashCode(),
            size = size,
        )

        is OptionsTarget.ForGenre -> SonaGenreCover(
            coverArtUris = target.genre.coverArtUris,
            seed = target.genre.id.hashCode(),
            size = size,
        )

        is OptionsTarget.ForPlaylist -> SonaPlaylistCover(
            coverArtUris = target.playlist.coverArtUris,
            seed = target.playlist.id.hashCode(),
            size = size,
        )

        is OptionsTarget.ForFolder -> SonaFolderCover(
            coverArtUris = target.folder.coverArtUris,
            seed = target.folder.path.hashCode(),
            size = size,
        )

        is OptionsTarget.ForSelection -> SonaSelectionCover(
            coverArtUris = remember(target.tracks) { rankedCoverArtUris(target.tracks.map { it.coverArtUri }) },
            seed = remember(target.tracks) { target.tracks.hashCode() },
            size = size,
        )
    }
}
