package com.lhacenmed.sona.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.INFO_SEPARATOR
import com.lhacenmed.sona.core.designsystem.component.SonaArtistCover
import com.lhacenmed.sona.core.designsystem.component.circularShape
import com.lhacenmed.sona.core.designsystem.theme.LocalCoverStyle
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.options.ArtistOptionsContext
import com.lhacenmed.sona.feature.library.options.OptionsAction
import com.lhacenmed.sona.feature.library.options.OptionsTarget
import com.lhacenmed.sona.feature.library.options.TrackOptionsContext
import com.lhacenmed.sona.feature.library.options.label
import com.lhacenmed.sona.feature.tageditor.artist.ArtistPictureSheet

data class ArtistDetailScreen(val artistId: Long) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val viewModel = hiltViewModel<ArtistDetailViewModel, ArtistDetailViewModel.Factory>(
            creationCallback = { factory -> factory.create(artistId) },
        )
        val artist by viewModel.artist.collectAsStateWithLifecycle()
        val tracks by viewModel.tracks.collectAsStateWithLifecycle()
        val genreNames by viewModel.genreNames.collectAsStateWithLifecycle()

        var isChoosingPicture by remember { mutableStateOf(false) }

        TrackListDetail(
            title = artist?.name ?: stringResource(R.string.options_type_artist),
            header = DetailHeaderContent(
                type = stringResource(R.string.options_type_artist),
                subhead = genreNames.joinToString(", ").ifEmpty { null },
                info = listOf(
                    countLabel(R.plurals.library_albums, artist?.albumCount ?: 0),
                    trackCountLabel(tracks.itemsOrEmpty.size),
                ).joinToString(INFO_SEPARATOR),
                cover = {
                    SonaArtistCover(
                        coverArtUris = artist?.coverArtUris.orEmpty(),
                        seed = artistId.hashCode(),
                        size = CoverArtDefaults.DetailHeaderSize,
                        modifier = Modifier
                            .clip(LocalCoverStyle.current.circularShape())
                            .clickable(
                                enabled = artist != null,
                                onClickLabel = OptionsAction.ARTIST_PICTURE.label,
                                role = Role.Button,
                            ) { isChoosingPicture = true },
                    )
                },
            ),
            onBack = navigator::back,
            viewModel = viewModel,
            emptyMessage = stringResource(R.string.artist_empty),
            collection = artist?.let { OptionsTarget.ForArtist(it, ArtistOptionsContext.FROM_DETAIL) },
            trackOptionsContext = TrackOptionsContext.FROM_ARTIST,
            // Every track here is the artist's, so each is told apart by its album - as Auxio's are.
            trackSubtitle = { it.album },
        )
        artist?.takeIf { isChoosingPicture }?.let { ArtistPictureSheet(it, onDismissRequest = { isChoosingPicture = false }) }
    }
}
