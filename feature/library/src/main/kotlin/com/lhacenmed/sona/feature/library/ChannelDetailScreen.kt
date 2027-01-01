package com.lhacenmed.sona.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.foundation.clickable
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
import com.lhacenmed.sona.core.designsystem.component.SonaArtistCover
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.circularShape
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.LocalCoverStyle
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.options.TrackOptionsContext
import com.lhacenmed.sona.feature.tageditor.R as TagEditorR
import com.lhacenmed.sona.feature.tageditor.artist.PictureOwner
import com.lhacenmed.sona.feature.tageditor.artist.PictureSheet

/** The channel [name]: its videos on this device - what an artist's screen is to songs. */
data class ChannelDetailScreen(val name: String) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val viewModel = hiltViewModel<ChannelDetailViewModel, ChannelDetailViewModel.Factory>(
            creationCallback = { factory -> factory.create(name) },
        )
        val videos by viewModel.tracks.collectAsStateWithLifecycle()
        val picture by viewModel.picture.collectAsStateWithLifecycle()
        // Its own picture - or, with none, the poster of its latest video.
        val coverArtUris = remember(videos, picture) {
            listOfNotNull(picture ?: videos.itemsOrEmpty.sortedByDescending { it.dateAddedSeconds }.firstNotNullOfOrNull { it.coverArtUri })
        }
        val pictureLabel = stringResource(TagEditorR.string.channel_picture_title)
        var isChoosingPicture by remember { mutableStateOf(false) }

        TrackListDetail(
            title = name,
            header = DetailHeaderContent(
                type = stringResource(R.string.options_type_channel),
                subhead = null,
                info = trackCountAndDuration(videos.itemsOrEmpty),
                cover = {
                    SonaArtistCover(
                        coverArtUris = coverArtUris,
                        seed = name.hashCode(),
                        size = CoverArtDefaults.DetailHeaderSize,
                        modifier = Modifier
                            .clip(LocalCoverStyle.current.circularShape())
                            .clickable(onClickLabel = pictureLabel, role = Role.Button) { isChoosingPicture = true },
                    )
                },
            ),
            onBack = navigator::back,
            viewModel = viewModel,
            emptyMessage = stringResource(R.string.channel_empty),
            // A channel is no collection of the library's own: its videos are chosen among here, as anywhere.
            collection = null,
            trackOptionsContext = TrackOptionsContext.FROM_CHANNEL,
            barActions = listOf(TopBarAction(label = pictureLabel, icon = SonaIcons.Image) { isChoosingPicture = true }),
        )
        if (isChoosingPicture) {
            PictureSheet(PictureOwner(viewModel.pictureId, name, coverArtUris, isChannel = true), onDismissRequest = { isChoosingPicture = false })
        }
    }
}
