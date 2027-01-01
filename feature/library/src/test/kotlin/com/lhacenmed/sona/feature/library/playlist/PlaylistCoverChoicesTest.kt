package com.lhacenmed.sona.feature.library.playlist

import android.os.Build
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.theme.CoverStyle
import com.lhacenmed.sona.core.designsystem.theme.SonaTheme
import com.lhacenmed.sona.core.designsystem.theme.ThemeColors
import com.lhacenmed.sona.core.designsystem.theme.ThemeConfig
import com.lhacenmed.sona.core.model.AppFont
import com.lhacenmed.sona.core.model.CollageLayout
import com.lhacenmed.sona.core.model.FastScrollTouchArea
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.ThemeMode
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [Build.VERSION_CODES.UPSIDE_DOWN_CAKE], qualifiers = "w400dp-h640dp-night-420dpi")
class PlaylistCoverChoicesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** Pictures only where SHOTS names a folder of them; each cover is a song's all the same. */
    private val covers = listOf("jjk", "gotham", "swalla", "learn", "quran", "slowrun", "hawl", "fann", "podcasts")
        .mapIndexed { index, name -> index + 1L to "file://${System.getenv("SHOTS")}/$name.png" }.toMap()

    /** Robolectric aborts where the first file opened is opened off the main thread, as the image loader does. */
    @Before
    fun openAPictureHere() {
        val picture = File(covers.values.first().removePrefix("file://"))
        if (picture.exists()) picture.inputStream().use { BitmapFactory.decodeFileDescriptor(it.fd) }
    }

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        SonaTheme(ThemeConfig(ThemeMode.DARK, false, ThemeColors.Seed(Color(0xFFB5552B)), AppFont.Default, null), CoverStyle(true, null, true, true), FastScrollTouchArea.Default) {
            Surface(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalBottomContentPadding provides 0.dp, content = content) }
        }
    }

    private fun shot(name: String) {
        val folder = System.getenv("SHOTS") ?: return
        repeat(15) { Thread.sleep(100); rule.waitForIdle() }
        File(folder, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `a kind shows only its own choices, and the first item is two taps away`() {
        var cover by mutableStateOf<PlaylistCover>(PlaylistCover.Default)
        var collage by mutableStateOf(PlaylistCover.Default as PlaylistCover.Collage)
        var imagesAsked = 0
        show {
            PlaylistCoverChoices(
                cover = cover,
                collage = collage,
                playlistId = 1,
                coverCount = covers.size,
                coverArtUrisOf = { if (it is PlaylistCover.Collage) covers.values.toList() else covers.values.take(1) },
                firstTitle = "Maghrebins",
                lastTitle = "Ta3ala Adalla3ak",
                chosenTrack = null,
                onKind = { kind ->
                    when (kind) {
                        PlaylistCoverKind.ONE -> cover = PlaylistCover.LastTrack
                        PlaylistCoverKind.SEVERAL -> cover = collage
                        PlaylistCoverKind.PHOTO -> imagesAsked++
                    }
                },
                onSelect = { cover = it; if (it is PlaylistCover.Collage) collage = it },
                onChooseTrack = {},
                onShuffle = {},
                onPickCovers = {},
                onPickImage = {},
            )
        }
        shot("choices-several")
        rule.onAllNodesWithText("First item").assertCountEquals(0)
        rule.onNodeWithText("Grid").performClick()
        rule.runOnIdle { assertEquals(CollageLayout.GRID, collage.layout) }

        rule.onNodeWithText("One item").performClick()
        rule.onNodeWithText("First item").performClick()
        rule.runOnIdle { assertEquals(PlaylistCover.FirstTrack, cover) }
        rule.onAllNodesWithText("Choose covers").assertCountEquals(0)
        shot("choices-one")
        rule.onNodeWithText("Photo").performClick()
        rule.runOnIdle { assertEquals(1, imagesAsked) }
    }

    @Test
    fun `a cover taken out leaves its place to the next one tapped`() {
        var picked: List<Long>? = null
        show { PlaylistCoverPicker(covers, titleOf = { "Song $it" }, initial = listOf(1, 2, 3, 4), onPicked = { picked = it }, onBack = {}) }
        shot("picker")
        // All four are taken: another has no place yet.
        rule.onNodeWithContentDescription("Song 5", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("Song 2", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Choose 1 more cover").assertExists()
        rule.onNodeWithContentDescription("Done").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Song 5", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("Done").performClick()
        rule.runOnIdle { assertEquals(listOf(1L, 5L, 3L, 4L), picked) }
    }

    @Test
    fun `places are filled from the first open`() {
        val open = longArrayOf(EMPTY_PLACE, 2, EMPTY_PLACE, 4)
        assertArrayEquals(longArrayOf(7, 2, EMPTY_PLACE, 4), open.tapped(7))
        assertArrayEquals(longArrayOf(7, 2, 9, 4), open.tapped(7).tapped(9))
        assertArrayEquals(longArrayOf(7, 2, 9, 4), open.tapped(7).tapped(9).tapped(8))
    }
}
