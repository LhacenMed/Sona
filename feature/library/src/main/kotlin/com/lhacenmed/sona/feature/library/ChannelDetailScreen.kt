package com.lhacenmed.sona.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.common.cover.rankedCoverArtUris
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.SonaArtistCover
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.options.TrackOptionsContext

/** The channel [name]: its videos on this device - what an artist's screen is to songs. */
data class ChannelDetailScreen(val name: String) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val viewModel = hiltViewModel<ChannelDetailViewModel, ChannelDetailViewModel.Factory>(
            creationCallback = { factory -> factory.create(name) },
        )
        val videos by viewModel.tracks.collectAsStateWithLifecycle()
        val coverArtUris = remember(videos) { rankedCoverArtUris(videos.itemsOrEmpty.map { it.coverArtUri }) }

        TrackListDetail(
            title = name,
            header = DetailHeaderContent(
                type = stringResource(R.string.options_type_channel),
                subhead = null,
                info = trackCountAndDuration(videos.itemsOrEmpty),
                cover = { SonaArtistCover(coverArtUris = coverArtUris, seed = name.hashCode(), size = CoverArtDefaults.DetailHeaderSize) },
            ),
            onBack = navigator::back,
            viewModel = viewModel,
            emptyMessage = stringResource(R.string.channel_empty),
            // A channel is no collection of the library's own: its videos are chosen among here, as anywhere.
            collection = null,
            trackOptionsContext = TrackOptionsContext.FROM_CHANNEL,
        )
    }
}
