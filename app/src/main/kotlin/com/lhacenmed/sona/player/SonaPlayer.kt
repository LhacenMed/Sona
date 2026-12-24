package com.lhacenmed.sona.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.lhacenmed.sona.core.datastore.LibraryTab
import com.lhacenmed.sona.core.navigation.AppNavigator
import com.lhacenmed.sona.core.navigation.LocalNavigator
import com.lhacenmed.sona.core.navigation.stack.ScreenStack
import com.lhacenmed.sona.feature.download.browser.BrowserScreen
import com.lhacenmed.sona.feature.equalizer.EqualizerScreen
import com.lhacenmed.sona.feature.library.AlbumDetailScreen
import com.lhacenmed.sona.feature.library.ArtistDetailScreen
import com.lhacenmed.sona.feature.library.ChannelDetailScreen
import com.lhacenmed.sona.feature.library.PlayingList
import com.lhacenmed.sona.feature.library.options.OptionsSheet
import com.lhacenmed.sona.feature.library.options.OptionsTarget
import com.lhacenmed.sona.feature.library.playingListOf
import com.lhacenmed.sona.feature.playback.PlaybackSpace
import com.lhacenmed.sona.feature.player.BottomSheetPlayerHost
import com.lhacenmed.sona.feature.player.PlayerLayer
import com.lhacenmed.sona.feature.player.PlayerLinks
import com.lhacenmed.sona.feature.settings.screen.LyricsScreen
import com.lhacenmed.sona.feature.tageditor.lyricseditor.LyricsEditorScreen
import com.lhacenmed.sona.feature.vault.VaultTrackOptionsSheet

/**
 * The app's one player, over every screen of [stack] - the library's, or while a Private Folder screen is on top the folder's,
 * each with the options its tracks have: the library's album and artist screens, the list its queue plays from, its lyrics
 * editor and its options sheet; the folder's own options. [onOpenLibraryTab] goes back to the library, on to a tab.
 */
@Composable
fun SonaPlayer(stack: ScreenStack, onOpenLibraryTab: (LibraryTab) -> Unit, content: @Composable (PlayerLayer) -> Unit) {
    val isPrivate = stack.isTopPrivate
    // A screen opened from the player has it step aside, and stay so after: opened again only by the user.
    val navigator = LocalNavigator.current
    val latestOpenLibraryTab = rememberUpdatedState(onOpenLibraryTab)
    val links = remember(isPrivate, navigator) {
        if (isPrivate) privateLinks(navigator) else libraryLinks(navigator) { tab -> latestOpenLibraryTab.value(tab) }
    }
    BottomSheetPlayerHost(
        space = if (isPrivate) PlaybackSpace.Private else PlaybackSpace.Library,
        isShown = stack.hasPlayer,
        stack = stack,
        links = links,
        content = content,
    )
}

private fun privateLinks(navigator: AppNavigator) = PlayerLinks(
    onOpenEqualizer = { navigator.go(EqualizerScreen) },
    onOpenLyricsSettings = { navigator.go(LyricsScreen) },
    trackOptionsSheet = { track, onDismissRequest -> VaultTrackOptionsSheet(track, onDismissRequest) },
)

private fun libraryLinks(navigator: AppNavigator, openLibraryTab: (LibraryTab) -> Unit) = PlayerLinks(
    onGoToAlbum = { albumId -> navigator.go(AlbumDetailScreen(albumId)) },
    onGoToArtist = { artistId -> navigator.go(ArtistDetailScreen(artistId)) },
    onGoToChannel = { name -> navigator.go(ChannelDetailScreen(name)) },
    // A collection's own screen, or the library's tab for the whole library and every video.
    onGoToPlayingFrom = { parent ->
        when (val list = playingListOf(parent)) {
            is PlayingList.OnScreen -> navigator.go(list.screen)
            is PlayingList.OnTab -> openLibraryTab(list.tab)
        }
    },
    onOpenEqualizer = { navigator.go(EqualizerScreen) },
    onOpenLyricsSettings = { navigator.go(LyricsScreen) },
    onEditLyrics = { trackId -> navigator.go(LyricsEditorScreen(trackId)) },
    // In the app's own browser, as its words: the search engine chosen for it.
    onSearchWeb = { query -> navigator.go(BrowserScreen(page = query)) },
    // The player and its queue open the same options sheet every track row in the library
    // opens - the app is where the two features are introduced to each other.
    trackOptionsSheet = { track, onDismissRequest -> OptionsSheet(target = OptionsTarget.ForTrack(track), onDismissRequest = onDismissRequest) },
)
