package com.lhacenmed.sona.feature.library.playlist

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.common.cover.pickedCoverArtUris
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.component.SonaTopAppBar
import com.lhacenmed.sona.core.designsystem.component.TopBarAction
import com.lhacenmed.sona.core.designsystem.component.rememberSelectionState
import com.lhacenmed.sona.core.designsystem.component.section.rememberSectionListState
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.AppFont
import com.lhacenmed.sona.core.designsystem.theme.CoverStyle
import com.lhacenmed.sona.core.designsystem.theme.SonaTheme
import com.lhacenmed.sona.core.designsystem.theme.ThemeColors
import com.lhacenmed.sona.core.designsystem.theme.ThemeConfig
import com.lhacenmed.sona.core.model.ThemeMode
import com.lhacenmed.sona.core.model.FastScrollTouchArea
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.PlaylistDownload
import com.lhacenmed.sona.feature.library.PlaylistFolderRow
import com.lhacenmed.sona.feature.library.PlaylistRow
import com.lhacenmed.sona.feature.library.PlaylistTile
import com.lhacenmed.sona.feature.library.infoLabel
import com.lhacenmed.sona.feature.library.selection.SelectionKey
import com.lhacenmed.sona.feature.library.selection.selectionKeyOf
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE], qualifiers = "w400dp-h860dp-night-420dpi")
class PlaylistShelvesListTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** After Favorites, which has the first. */
    private var nextId = 2L

    private fun playlist(name: String, count: Int, cover: String, isVideo: Boolean = true, pinned: Boolean = false, downloaded: Boolean = false, channel: Boolean = false, folder: String? = null, downloading: PlaylistDownload? = null) =
        Playlist(
            id = nextId++, name = name, isBuiltIn = false, trackCount = count, videoCount = if (isVideo) count else 0, cover = PlaylistCover.Default,
            coverArtUris = System.getenv("SHOTS")?.let { folder -> pickedCoverArtUris(listOf(cover, "quran", "learn", "jjk", "swalla", "podcasts", "gotham", "slowrun").map { "file://$folder/$it.png" }, name.hashCode()) }.orEmpty(),
            isPinned = pinned, isDownloaded = downloaded, isChannel = channel, folder = folder, downloading = downloading,
        )

    private val playlists = listOf(
        playlist("Qur'an", 29, "quran", isVideo = false, pinned = true), playlist("Learn chess", 8, "learn", pinned = true), playlist("Jujutsu Kaisen", 19, "jjk", pinned = true), playlist("Night drive", 41, "swalla", isVideo = false, pinned = true),
        playlist("Podcasts", 2, "podcasts"), playlist("الفن الموريتاني الأصيل", 10, "fann", isVideo = false), playlist("Old songs", 44, "hawl", isVideo = false),
        playlist("Shelved", 4, "podcasts"), playlist("Tidinit", 3, "hawl", isVideo = false, folder = "Mauritanian music"), playlist("Hidden away", 3, "hawl"),
        playlist("CHESS SLOWRUN", 55, "slowrun", downloaded = true), playlist("Endgame course", 12, "learn", downloaded = true, downloading = PlaylistDownload(12, 20)),
        playlist("GothamChess", 3, "gotham", downloaded = true, channel = true),
    )

    private lateinit var selection: SelectionState
    private var seenAll: PlaylistShelf? = null
    private var opened: String? = null
    private var isGrid by mutableStateOf(false)

    private fun show() = rule.setContent {
        SonaTheme(ThemeConfig(ThemeMode.DARK, false, ThemeColors.Seed(Color(0xFFB5552B)), AppFont.Default, null), CoverStyle(true, null, true, true), FastScrollTouchArea.Default) {
            Surface(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalBottomContentPadding provides 0.dp) {
                    selection = rememberSelectionState()
                    Column {
                        SonaTopAppBar(
                            title = "Playlists",
                            onNavigateBack = {},
                            actions = listOf(TopBarAction("Search", SonaIcons.Search) {}, TopBarAction("Grid", SonaIcons.GridLayout) {}),
                        )
                        PlaylistShelvesList(
                            pinned = playlists.filter { it.isPinned },
                            shelves = shelvesOf(playlists),
                            sections = rememberSectionListState(),
                            columns = 2,
                            isGrid = isGrid,
                            selection = selection,
                            pinnedTile = { playlist, modifier -> PinnedPlaylistTile(playlist, selection, { false }, { false }, { opened = playlist.name }, modifier) },
                            onSeeAll = { seenAll = it },
                            row = { row, color ->
                                when (row) {
                                    is PlaylistsRow.OfFolder -> PlaylistFolderRow(row.name, row.playlists.size, selection, { false }, { false }, {}, color)
                                    is PlaylistsRow.OfPlaylist -> PlaylistRow(row.playlist, selection, { false }, { false }, {}, {}, containerColor = color)
                                }
                            },
                            tile = { row, modifier ->
                                val playlist = (row as? PlaylistsRow.OfPlaylist)?.playlist
                                PlaylistTile(
                                    title = playlist?.name ?: (row as PlaylistsRow.OfFolder).name, subtitle = playlist?.infoLabel().orEmpty(), coverArtUris = playlist?.coverArtUris.orEmpty(),
                                    seed = 0, isPinned = false, selection = selection, selectionKey = selectionKeyOf(playlist), isCurrent = { false }, isPlaying = { false }, onClick = {},
                                    onOpenOptions = {}, modifier = modifier, isFolder = playlist == null,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    private fun shot(name: String) {
        val folder = System.getenv("SHOTS") ?: return
        repeat(15) { Thread.sleep(100); rule.waitForIdle() }
        File(folder, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `a shelf shows its first rows, leads to the rest, folds away, and is selected from`() {
        show()
        shot("real-list")
        rule.onAllNodesWithText("Hidden away").assertCountEquals(0)
        rule.onAllNodesWithText("Mauritanian music").assertCountEquals(1)
        rule.onAllNodesWithText("12 of 20 saved").assertCountEquals(1)
        // Every pinned one is there, and leads to itself; no heading says what is plain to see.
        rule.onNodeWithText("Night drive").performClick()
        rule.runOnIdle { assertEquals("Night drive", opened) }
        rule.onAllNodesWithText("Your playlists").assertCountEquals(0)
        // Only a shelf holding more than it shows leads anywhere: the user's own.
        rule.onAllNodesWithText("See all").assertCountEquals(1)[0].performClick()
        rule.runOnIdle { assertEquals(PlaylistShelf.MADE, seenAll) }

        rule.onNodeWithText("Learn chess").performTouchInput { longClick() }
        rule.onNodeWithText("Podcasts").performClick()
        // A folder is no playlist: tapped while a selection runs, it does nothing.
        rule.onNodeWithText("Mauritanian music").performClick()
        rule.runOnIdle { assertEquals(setOf(SelectionKey.Playlist(3), SelectionKey.Playlist(6)), selection.selectedKeys.toSet()) }
        shot("real-selected")

        rule.onNodeWithText("Downloaded").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Endgame course").assertCountEquals(0)
        shot("real-folded")
        isGrid = true
        rule.waitForIdle()
        shot("real-grid")
    }
}
