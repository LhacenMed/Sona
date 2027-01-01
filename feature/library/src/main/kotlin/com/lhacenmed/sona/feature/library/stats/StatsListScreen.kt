package com.lhacenmed.sona.feature.library.stats

import com.lhacenmed.sona.core.datastore.LibrarySettings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.lhacenmed.sona.core.designsystem.component.LocalRowReveal
import com.lhacenmed.sona.core.designsystem.component.listRowReveal
import com.lhacenmed.sona.core.designsystem.component.revealedRow
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.data.playlist.topCoverArtUris
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.INFO_SEPARATOR
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SonaPlaylistCover
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.coverSeed
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.BuiltInList
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.Screen
import com.lhacenmed.sona.feature.library.ContinueWatching
import com.lhacenmed.sona.feature.library.DetailHeaderContent
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.TrackListDetail
import com.lhacenmed.sona.feature.library.TrackListDetailViewModel
import com.lhacenmed.sona.feature.library.trackCountAndDuration
import com.lhacenmed.sona.feature.playback.PlaybackController
import com.lhacenmed.sona.core.designsystem.R as DesignR
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** All of what Listening stats ranks in [category] for [choice] - or, with none, the tracks new in it. */
data class StatsListScreen(val choice: StatsChoice, val category: TopCategory?) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.current
        val text = rememberStatsText()
        val viewModel = hiltViewModel<StatsListViewModel, StatsListViewModel.Factory>(creationCallback = { it.create(choice, category) })
        val content by viewModel.content.collectAsStateWithLifecycle()
        val title = stringResource(if (category == null) R.string.stats_new_songs_title else DesignR.string.built_in_most_played)
        val kind = category?.let { stringResource(it.titleRes) }
        val subtitle = content?.let { listOfNotNull(kind, text.label(choice.period, it.today)).joinToString(INFO_SEPARATOR) }

        if (category == null || category == TopCategory.SONGS || category == TopCategory.VIDEOS) {
            val tracks by viewModel.tracks.collectAsStateWithLifecycle()
            val plays = content?.top.orEmpty()[category].orEmpty().filterIsInstance<TopItem.OfTrack>().associate { it.track.id to it.plays }
            TrackListDetail(
                title = title,
                header = DetailHeaderContent(
                    type = stringResource(DesignR.string.listening_stats_title),
                    subhead = subtitle,
                    info = trackCountAndDuration(tracks.itemsOrEmpty),
                    cover = {
                        SonaPlaylistCover(
                            coverArtUris = tracks.itemsOrEmpty.topCoverArtUris(),
                            seed = BuiltInList.MOST_PLAYED.coverSeed,
                            size = CoverArtDefaults.DetailHeaderSize,
                            cornerRadius = CoverArtDefaults.DetailHeaderCornerRadius,
                        )
                    },
                ),
                onBack = navigator::back,
                viewModel = viewModel,
                emptyMessage = stringResource(R.string.stats_empty_title),
                collection = null,
                trackSubtitle = { track ->
                    // The count first: a long artist is what gives way.
                    listOfNotNull(plays[track.id]?.let { text.count(R.plurals.stats_plays, it) }, track.knownArtist.takeIf { it.isNotEmpty() }).joinToString(INFO_SEPARATOR)
                },
            )
        } else {
            val statsViewModel: ListeningStatsViewModel = hiltViewModel()
            val items = content?.top.orEmpty()[category].orEmpty()
            Column(modifier = Modifier.fillMaxSize()) {
                SonaTopAppBar(
                    title = title,
                    subtitle = subtitle,
                    onNavigateBack = navigator::back,
                )
                val listState = rememberLazyListState()
                val reveal = listRowReveal(content == null)
                FastScroller(listState, Modifier.fillMaxSize()) { overscrollEffect ->
                    LazyColumn(
                        state = listState,
                        overscrollEffect = overscrollEffect,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = SonaComponentStyle.ContentHorizontalPadding,
                            end = SonaComponentStyle.ContentHorizontalPadding,
                            bottom = LocalBottomContentPadding.current,
                        ),
                    ) {
                        if (content == null) item { RankSkeleton() }
                        itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                            CompositionLocalProvider(LocalRowReveal provides reveal) {
                                val motion = if (reveal == null) Modifier.animateItem() else Modifier.revealedRow(index)
                                RankRow(index + 1, items.size, item, text, onClick = { openTopItem(item, items, navigator, statsViewModel) }, modifier = motion)
                            }
                        }
                    }
                }
            }
        }
    }
}

@HiltViewModel(assistedFactory = StatsListViewModel.Factory::class)
class StatsListViewModel @AssistedInject constructor(
    @Assisted choice: StatsChoice,
    @Assisted category: TopCategory?,
    contents: StatsContents,
    repository: LibraryRepository,
    playbackController: PlaybackController,
    continueWatching: ContinueWatching,
    librarySettings: LibrarySettings,
) : TrackListDetailViewModel(playbackController, repository, librarySettings, continueWatching) {

    @AssistedFactory
    interface Factory {
        fun create(choice: StatsChoice, category: TopCategory?): StatsListViewModel
    }

    override val playbackParent: PlaybackParent = if (category == null) PlaybackParent.RecentlyPlayed else PlaybackParent.MostPlayed

    val content: StateFlow<StatsContent?> = contents.of(choice)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    override val tracks: StateFlow<LibraryContent<Track>> = contents.of(choice)
        .map { content ->
            LibraryContent.Ready(
                if (category == null) content.newTracks else content.top[category].orEmpty().filterIsInstance<TopItem.OfTrack>().map { it.track },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryContent.Loading)
}
